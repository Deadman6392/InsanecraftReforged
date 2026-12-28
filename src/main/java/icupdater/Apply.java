package icupdater;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The helper process: finishes an update whose files the running game held open (as a rule only the updater's own
 * jar). The game starts it from a copy of the jar and exits; this waits until the files are free, carries out
 * {@code icupdater/plan.txt} and tells the player to press Play again.
 *
 * <pre>
 * java -cp helper.jar icupdater.Apply &lt;profile folder&gt;          finish a plan
 * java -cp icupdater.jar icupdater.Apply check &lt;profile folder&gt;  run the update check outside the game (tests)
 * </pre>
 */
public final class Apply {
    private Apply() {
    }

    static Ui ui(String skipLabel) {
        return Boolean.getBoolean("icupdater.console") ? new Ui.Console() : SwingUi.create(skipLabel);
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && args[0].equals("check")) {
            System.out.println("result: " + new Updater(new File(args[1]), ui("Skip update")).run());
            System.exit(0);
        }
        if (args.length != 1) {
            System.out.println("usage: icupdater.Apply [check] <profile folder>");
            System.exit(2);
        }
        File home = new File(args[0]).getAbsoluteFile();
        File work = new File(home, "icupdater");
        File planFile = new File(work, "plan.txt");
        File pending = new File(work, "pending.txt");
        if (!planFile.isFile() || !pending.isFile()) {
            System.exit(0);
        }
        String version = "?";
        long serial = 0;
        int kept = 0;
        List<String> todo = new ArrayList<String>();
        for (String line : new String(Files2.read(planFile), StandardCharsets.UTF_8).split("\r?\n")) {
            if (line.startsWith("version ")) {
                version = line.substring(8).trim();
            } else if (line.startsWith("serial ")) {
                serial = Long.parseLong(line.substring(7).trim());
            } else if (line.startsWith("kept ")) {
                kept = Integer.parseInt(line.substring(5).trim());
            } else if (line.startsWith("install ") || line.startsWith("remove ")) {
                todo.add(line);
            }
        }
        Ui ui = ui(null);
        ui.status("Installing update " + version);
        long end = System.currentTimeMillis() + 120000L;
        while (true) {
            List<String> left = new ArrayList<String>();
            for (String line : todo) {
                boolean ok;
                if (line.startsWith("remove ")) {
                    ok = Files2.remove(new File(home, Manifest.checkPath(line.substring(7))));
                } else {
                    String[] p = line.split(" ", 3);
                    ok = Manifest.isSha(p[1])
                            && Files2.install(new File(new File(work, "staging"), p[1]), new File(home, Manifest.checkPath(p[2])));
                }
                if (!ok) {
                    left.add(line);
                }
            }
            todo = left;
            if (todo.isEmpty() || System.currentTimeMillis() > end) {
                break;
            }
            Thread.sleep(500L);
        }
        if (todo.isEmpty()) {
            Updater.finish(work, Files.readAllBytes(pending.toPath()), serial);
            Updater.log(work, "helper: now on " + version);
            File notes = new File(work, "notes-" + version + ".txt");
            if (notes.isFile()) {
                ui.notes(new String(Files2.read(notes), StandardCharsets.UTF_8));
            }
            ui.message("InsaneCraft Reforged was updated to " + version + ".\nPress Play again to start the game."
                    + (kept == 0 ? "" : "\n" + kept + (kept == 1 ? " file you had changed was" : " files you had changed were")
                            + " replaced. Your copies are in icupdater/backup."));
        } else {
            String first = todo.get(0);
            Updater.log(work, "helper: " + todo.size() + " files still in use, first: " + first);
            ui.message("The update to " + version + " could not replace " + first.substring(first.lastIndexOf(' ') + 1)
                    + ".\nClose the game completely, then press Play again.");
        }
        System.exit(0);
    }
}
