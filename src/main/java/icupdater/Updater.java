package icupdater;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Brings the profile folder in line with the release the update site names, before the game loads a single mod.
 *
 * <p>Working folder {@code <profile>/icupdater}:
 * <ul>
 * <li>{@code updater.properties}: {@code url} (one or more site addresses, separated by spaces) and {@code enabled}.
 * No file, no url or {@code enabled=false}: the updater does nothing. Test and development profiles have no file.
 * Only https addresses are used (http is accepted for this machine itself, for tests).</li>
 * <li>{@code installed.txt}: the manifest of the release this profile is on. Release zips carry it.</li>
 * <li>{@code staging/}: downloaded files, named by their SHA-256, kept until the update is in place.</li>
 * <li>{@code backup/<time>-before-<version>/}: the player's own version of every file an update replaced or
 * removed (see below).</li>
 * <li>{@code notes-<version>.txt}: the patch notes of the installed release.</li>
 * <li>{@code updater.log}.</li>
 * </ul>
 *
 * <p>The site is laid out like the releases of a GitHub repository ({@code url} is
 * {@code https://github.com/<owner>/<repository>/releases}): {@code latest/download/latest.txt} with its signature
 * {@code latest.sig} names the current release, its manifest and its patch notes; the manifest names the packs
 * ({@code download/<tag>/files.pack}) and where in them each file is.
 *
 * <p>Rules:
 * <ul>
 * <li>Files under {@code mods/} that a release lists always end up exactly as the manifest says.</li>
 * <li>Any other file is replaced only when the release changed it since the installed one (or it is missing), so a
 * setting the player changed stays until a release changes that file.</li>
 * <li>A file the installed release had and the new one has not is removed. Files no release ever listed (a player's
 * own mods, OptiFine, worlds, screenshots, options) are never touched.</li>
 * <li>Before a file is replaced or removed, it is copied to the backup folder unless it is byte for byte what the
 * installed release put there. Nothing of the player's is ever lost to an update.</li>
 * <li>Every downloaded byte is checked against a SHA-256 that the signed {@code latest.txt} vouches for.</li>
 * <li>No answer from the site, a bad signature or a failed download: the game starts as it is.</li>
 * </ul>
 */
final class Updater {
    enum Result {
        /** Go on starting the game. */
        CONTINUE,
        /** Mods were replaced: the game must be started again. */
        RESTART
    }

    static final String LATEST_HEADER = "icupdater-latest 1";

    private final File home;
    private final File work;
    private final File staging;
    private final Ui ui;
    private final List<String> urls = new ArrayList<String>();

    Updater(File home, Ui ui) {
        home = home.getAbsoluteFile();
        this.home = home;
        this.work = new File(home, "icupdater");
        this.staging = new File(work, "staging");
        this.ui = ui;
    }

    Result run() {
        try {
            return update();
        } catch (Throwable t) {
            log("update failed, starting the game as it is: " + t);
            return Result.CONTINUE;
        } finally {
            ui.close();
        }
    }

    private Result update() throws Exception {
        File propsFile = new File(work, "updater.properties");
        if (!propsFile.isFile()) {
            return Result.CONTINUE;
        }
        Properties props = new Properties();
        InputStream pin = new FileInputStream(propsFile);
        try {
            props.load(pin);
        } finally {
            pin.close();
        }
        if (!"true".equalsIgnoreCase(props.getProperty("enabled", "true").trim())) {
            return Result.CONTINUE;
        }
        for (String u : props.getProperty("url", "").trim().split("\\s+")) {
            if (allowed(u)) {
                urls.add(u.endsWith("/") ? u.substring(0, u.length() - 1) : u);
            } else if (!u.isEmpty()) {
                log("ignored address (https only): " + u);
            }
        }
        if (urls.isEmpty()) {
            return Result.CONTINUE;
        }

        byte[] latest = fetchSmall("/latest/download/latest.txt", 1 << 16);
        byte[] sig = latest == null ? null : fetchSmall("/latest/download/latest.sig", 1 << 16);
        if (latest == null || sig == null) {
            log("no answer from the update site");
            return Result.CONTINUE;
        }
        if (!Sign.verify(latest, sig)) {
            log("the update site's latest.txt has a wrong signature; ignored");
            return Result.CONTINUE;
        }
        Map<String, String> info = keyValues(latest);
        String version = info.get("version");
        String manifestSha = info.get("manifest");
        String manifestAt = info.get("manifest-at");
        long serial = Long.parseLong(info.get("serial"));
        if (version == null || !version.matches("[A-Za-z0-9._-]{1,40}") || manifestSha == null
                || !Manifest.isSha(manifestSha) || !relative(manifestAt)) {
            log("latest.txt is incomplete; ignored");
            return Result.CONTINUE;
        }
        if (serial < readSerial()) {
            log("the update site offers an older release than the installed one; ignored");
            return Result.CONTINUE;
        }

        File installedFile = new File(work, "installed.txt");
        byte[] installedBytes = installedFile.isFile() ? Files2.read(installedFile) : null;
        if (installedBytes != null && Files2.sha256(installedBytes).equals(manifestSha)) {
            return Result.CONTINUE;
        }

        byte[] manifestBytes = fetchSmall("/" + manifestAt, 32 << 20);
        if (manifestBytes == null || !Files2.sha256(manifestBytes).equals(manifestSha)) {
            log("the manifest of " + version + " could not be fetched");
            return Result.CONTINUE;
        }
        Manifest next = Manifest.parse(manifestBytes);
        Manifest prev = null;
        if (installedBytes != null) {
            try {
                prev = Manifest.parse(installedBytes);
            } catch (RuntimeException e) {
                log("installed.txt is unreadable; every file will be checked");
            }
        }
        // leftovers of an update that did not finish; this run plans again from the files as they are
        new File(work, "plan.txt").delete();
        new File(work, "pending.txt").delete();

        List<Manifest.Entry> installs = new ArrayList<Manifest.Entry>();
        for (Manifest.Entry e : next.files.values()) {
            File f = new File(home, e.path);
            boolean need;
            if (!f.isFile()) {
                need = true;
            } else if (Manifest.isMod(e.path) || prev == null) {
                need = !Files2.matches(f, e);
            } else {
                Manifest.Entry old = prev.files.get(e.path);
                need = (old == null || !old.sha.equals(e.sha)) && !Files2.matches(f, e);
            }
            if (need) {
                installs.add(e);
            }
        }
        Set<String> listed = new HashSet<String>();
        for (String p : next.files.keySet()) {
            listed.add(p.toLowerCase(Locale.ROOT));
        }
        List<String> removes = new ArrayList<String>();
        List<String> candidates = new ArrayList<String>(next.deletes);
        if (prev != null) {
            candidates.addAll(prev.files.keySet());
        }
        for (String p : candidates) {
            if (!listed.contains(p.toLowerCase(Locale.ROOT)) && new File(home, p).isFile() && !removes.contains(p)) {
                removes.add(p);
            }
        }

        if (installs.isEmpty() && removes.isEmpty()) {
            finish(work, manifestBytes, serial);
            log("already on " + version);
            return Result.CONTINUE;
        }
        log("update to " + version + ": " + installs.size() + " files to install, " + removes.size() + " to remove");

        // the patch notes: shown while the update runs and kept in the working folder
        String notesSha = info.get("notes");
        if (notesSha != null && Manifest.isSha(notesSha) && relative(info.get("notes-at"))) {
            byte[] notes = fetchSmall("/" + info.get("notes-at"), 1 << 19);
            if (notes != null && Files2.sha256(notes).equals(notesSha)) {
                Files.write(new File(work, "notes-" + version + ".txt").toPath(), notes);
                ui.notes(new String(notes, StandardCharsets.UTF_8));
            }
        }

        // download what is not staged yet
        staging.mkdirs();
        Map<String, Manifest.Entry> blobs = new LinkedHashMap<String, Manifest.Entry>();
        long total = 0;
        for (Manifest.Entry e : installs) {
            if (!blobs.containsKey(e.sha) && !Files2.matches(new File(staging, e.sha), e)) {
                blobs.put(e.sha, e);
                total += e.size;
            }
        }
        if (!blobs.isEmpty()) {
            ui.status("Downloading update " + version + " (" + megabytes(total) + ")");
            if (!downloadAll(next, new ArrayList<Manifest.Entry>(blobs.values()), total)) {
                if (ui.cancelled()) {
                    log("update skipped by the player");
                } else {
                    log("download failed");
                    ui.message("The update to " + version + " could not be downloaded.\n"
                            + "The game will start without it. The server may refuse the old version.");
                }
                return Result.CONTINUE;
            }
        }

        // put it in place; whatever the running game holds open is left to the helper
        ui.status("Installing update " + version);
        ui.progress(0, 0);
        boolean modsChanged = false;
        List<String> plan = new ArrayList<String>();
        File backupDir = new File(new File(work, "backup"),
                new SimpleDateFormat("yyyy-MM-dd_HHmmss").format(new Date()) + "-before-" + version);
        int kept = 0;
        for (String p : removes) {
            kept += backup(p, prev, backupDir);
        }
        for (Manifest.Entry e : installs) {
            kept += backup(e.path, prev, backupDir);
        }
        if (kept < 0) {
            log("a file of the player's could not be copied to the backup folder; nothing was changed");
            ui.message("The update to " + version + " was not installed: a backup copy could not be written.\n"
                    + "The game will start without it.");
            return Result.CONTINUE;
        }
        if (kept > 0) {
            log(kept + " files that differed from the installed release were copied to " + backupDir);
        }
        String keptNote = kept == 0 ? "" : "\n" + kept + (kept == 1 ? " file you had changed was" : " files you had changed were")
                + " replaced. Your copies are in icupdater/backup.";
        for (String p : removes) {
            modsChanged |= Manifest.isMod(p);
            if (!Files2.remove(new File(home, p))) {
                plan.add("remove " + p);
            }
        }
        for (Manifest.Entry e : installs) {
            modsChanged |= Manifest.isMod(e.path);
            if (!Files2.install(new File(staging, e.sha), new File(home, e.path))) {
                plan.add("install " + e.sha + " " + e.path);
            }
        }
        if (plan.isEmpty()) {
            finish(work, manifestBytes, serial);
            log("now on " + version);
            if (!modsChanged) {
                return Result.CONTINUE;
            }
            ui.message("InsaneCraft Reforged was updated to " + version + ".\nPress Play again to start the game."
                    + keptNote);
            return Result.RESTART;
        }

        log(plan.size() + " files are in use; the helper finishes the update after the game has closed");
        StringBuilder sb = new StringBuilder();
        sb.append("version ").append(version).append('\n').append("serial ").append(serial).append('\n');
        for (String line : plan) {
            sb.append(line).append('\n');
        }
        if (kept > 0) {
            sb.append("kept ").append(kept).append('\n');
        }
        Files.write(new File(work, "pending.txt").toPath(), manifestBytes);
        Files.write(new File(work, "plan.txt").toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
        ui.close();
        if (!startHelper()) {
            ui.message("The update to " + version + " could not be finished.\n"
                    + "Close the game and the launcher, then start again.");
        }
        return Result.RESTART;
    }

    /**
     * Copies the file to the backup folder unless it is exactly what the installed release put there. Returns 1 when a
     * copy was made, 0 when none was needed, and a large negative number when a needed copy failed (the caller then
     * leaves everything alone).
     */
    private int backup(String path, Manifest prev, File backupDir) {
        File f = new File(home, path);
        if (!f.isFile()) {
            return 0;
        }
        Manifest.Entry old = prev == null ? null : prev.files.get(path);
        if (old != null && Files2.matches(f, old)) {
            return 0;
        }
        try {
            File to = new File(backupDir, path);
            to.getParentFile().mkdirs();
            Files.copy(f.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return 1;
        } catch (IOException e) {
            log("backup of " + path + ": " + e);
            return -1000000;
        }
    }

    /** https, or http to this machine itself (tests). */
    static boolean allowed(String address) {
        return address.startsWith("https://") || address.startsWith("http://127.0.0.1:")
                || address.startsWith("http://localhost:");
    }

    /** An address inside the site: no scheme, no climbing out. */
    static boolean relative(String at) {
        return at != null && at.matches("[A-Za-z0-9._/-]+") && !at.contains("..") && !at.startsWith("/");
    }

    /** Records that the profile is on this release and clears the downloads. */
    static void finish(File work, byte[] manifestBytes, long serial) throws IOException {
        work.mkdirs();
        Files.write(new File(work, "installed.txt").toPath(), manifestBytes);
        Files.write(new File(work, "serial.txt").toPath(), Long.toString(serial).getBytes(StandardCharsets.UTF_8));
        new File(work, "plan.txt").delete();
        new File(work, "pending.txt").delete();
        Files2.deleteTree(new File(work, "staging"));
    }

    private long readSerial() {
        try {
            return Long.parseLong(new String(Files2.read(new File(work, "serial.txt")), StandardCharsets.UTF_8).trim());
        } catch (Exception e) {
            return Long.MIN_VALUE;
        }
    }

    /**
     * Starts a second Java process from a copy of this jar. It waits for the game to let go of its files, finishes the
     * plan and tells the player to press Play again.
     */
    private boolean startHelper() {
        try {
            File self = new File(Updater.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            File[] old = work.listFiles();
            if (old != null) {
                for (File f : old) {
                    if (f.getName().startsWith("helper-") && f.getName().endsWith(".jar")) {
                        f.delete();
                    }
                }
            }
            File copy = new File(work, "helper-" + System.currentTimeMillis() + ".jar");
            Files.copy(self.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING);
            File bin = new File(System.getProperty("java.home"), "bin");
            File java = new File(bin, "javaw.exe");
            if (!java.isFile()) {
                java = new File(bin, "java");
            }
            List<String> cmd = new ArrayList<String>();
            cmd.add(java.getPath());
            if (Boolean.getBoolean("icupdater.console")) {
                cmd.add("-Dicupdater.console=true");
            }
            cmd.add("-cp");
            cmd.add(copy.getPath());
            cmd.add("icupdater.Apply");
            cmd.add(home.getAbsolutePath());
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(home);
            pb.redirectErrorStream(true);
            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(work, "helper.log")));
            pb.start();
            return true;
        } catch (Throwable t) {
            log("the helper could not be started: " + t);
            return false;
        }
    }

    // ---------------------------------------------------------------------------------------------- network

    private byte[] fetchSmall(String path, int limit) {
        for (String base : urls) {
            try {
                HttpURLConnection c = open(base + path, -1, -1, 4000, 8000);
                try {
                    InputStream in = c.getInputStream();
                    try {
                        return Files2.readAll(in, limit);
                    } finally {
                        in.close();
                    }
                } finally {
                    c.disconnect();
                }
            } catch (Exception e) {
                log(base + path + ": " + e);
            }
        }
        return null;
    }

    /**
     * Opens the address, following up to five redirects (GitHub sends release downloads on to its file servers), and
     * wants a 200, or a 206 when a byte range was asked for ({@code from} at least 0). Redirects may only lead to
     * addresses {@link #allowed} accepts.
     */
    private static HttpURLConnection open(String address, long from, long to, int connectMs, int readMs)
            throws IOException {
        String at = address;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(at).openConnection();
            c.setConnectTimeout(connectMs);
            c.setReadTimeout(readMs);
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent", "icupdater");
            c.setRequestProperty("Accept-Encoding", "identity");
            if (from >= 0) {
                c.setRequestProperty("Range", "bytes=" + from + "-" + to);
            }
            int code = c.getResponseCode();
            if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                String next = new URL(new URL(at), c.getHeaderField("Location")).toString();
                c.disconnect();
                if (!allowed(next)) {
                    throw new IOException("redirect to an address that is not https");
                }
                at = next;
                continue;
            }
            if (code != 200 && !(code == 206 && from >= 0)) {
                c.disconnect();
                throw new IOException("HTTP " + code);
            }
            return c;
        }
        throw new IOException("too many redirects");
    }

    private long done;

    /**
     * Fetches the files into the staging folder. Per pack, the files wanted are fetched in runs: neighbours in the
     * pack (or nearly, up to 256 KB apart) come in one request. Each file is checked against its SHA-256 before it
     * counts. Three rounds; a round only asks for what is still missing.
     */
    private boolean downloadAll(Manifest m, List<Manifest.Entry> wanted, long total) {
        for (int round = 0; round < 3; round++) {
            Map<String, List<Manifest.Entry>> byPack = new LinkedHashMap<String, List<Manifest.Entry>>();
            done = 0;
            for (Manifest.Entry e : wanted) {
                File dest = new File(staging, e.sha);
                if (Files2.matches(dest, e)) {
                    done += e.size;
                    continue;
                }
                if (e.size == 0) {
                    try {
                        Files.write(dest.toPath(), new byte[0]);
                    } catch (IOException ex) {
                        log("staging: " + ex);
                        return false;
                    }
                    continue;
                }
                List<Manifest.Entry> list = byPack.get(e.pack);
                if (list == null) {
                    byPack.put(e.pack, list = new ArrayList<Manifest.Entry>());
                }
                list.add(e);
            }
            if (byPack.isEmpty()) {
                return true;
            }
            ui.progress(done, total);
            for (Map.Entry<String, List<Manifest.Entry>> pack : byPack.entrySet()) {
                List<Manifest.Entry> list = pack.getValue();
                java.util.Collections.sort(list, new java.util.Comparator<Manifest.Entry>() {
                    @Override
                    public int compare(Manifest.Entry a, Manifest.Entry b) {
                        return Long.compare(a.offset, b.offset);
                    }
                });
                int i = 0;
                while (i < list.size()) {
                    int j = i + 1;
                    long end = list.get(i).offset + list.get(i).size;
                    while (j < list.size() && list.get(j).offset >= end && list.get(j).offset - end <= 262144L) {
                        end = list.get(j).offset + list.get(j).size;
                        j++;
                    }
                    if (ui.cancelled()) {
                        return false;
                    }
                    fetchRun(m.packs.get(pack.getKey()), list.subList(i, j), end, total);
                    if (ui.cancelled()) {
                        return false;
                    }
                    i = j;
                }
            }
        }
        for (Manifest.Entry e : wanted) {
            if (!Files2.matches(new File(staging, e.sha), e)) {
                return false;
            }
        }
        return true;
    }

    /** One request for a run of files that lie one after the other in a pack. Failures are logged; the caller rechecks. */
    private void fetchRun(String packAt, List<Manifest.Entry> run, long end, long total) {
        long start = run.get(0).offset;
        for (String base : urls) {
            String address = base + "/" + packAt;
            long counted = 0;
            try {
                HttpURLConnection c = open(address, start, end - 1, 8000, 30000);
                try {
                    InputStream in = c.getInputStream();
                    try {
                        // a host that ignores the range sends the pack from its first byte
                        long pos = c.getResponseCode() == 206 ? start : 0;
                        byte[] buf = new byte[1 << 16];
                        for (Manifest.Entry e : run) {
                            if (Files2.matches(new File(staging, e.sha), e)) {
                                continue;       // the same content twice in one run
                            }
                            while (pos < e.offset) {
                                int n = in.read(buf, 0, (int) Math.min(buf.length, e.offset - pos));
                                if (n < 0) {
                                    throw new IOException("the pack ends early");
                                }
                                pos += n;
                            }
                            if (pos != e.offset) {
                                throw new IOException("files overlap in the pack");
                            }
                            File part = new File(staging, e.sha + ".part");
                            MessageDigest md = Files2.digest();
                            OutputStream out = new FileOutputStream(part);
                            try {
                                long left = e.size;
                                while (left > 0) {
                                    if (ui.cancelled()) {
                                        return;
                                    }
                                    int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                                    if (n < 0) {
                                        throw new IOException("the pack ends early");
                                    }
                                    md.update(buf, 0, n);
                                    out.write(buf, 0, n);
                                    left -= n;
                                    pos += n;
                                    counted += n;
                                    ui.progress(done + counted, total);
                                }
                            } finally {
                                out.close();
                            }
                            if (!Files2.hex(md.digest()).equals(e.sha)) {
                                part.delete();
                                throw new IOException("content does not match the manifest: " + e.path);
                            }
                            Files.move(part.toPath(), new File(staging, e.sha).toPath(), StandardCopyOption.REPLACE_EXISTING);
                        }
                    } finally {
                        in.close();
                    }
                } finally {
                    c.disconnect();
                }
                done += counted;
                return;
            } catch (Exception ex) {
                log(address + " bytes " + start + "-" + (end - 1) + ": " + ex);
                for (Manifest.Entry e : run) {
                    new File(staging, e.sha + ".part").delete();
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ small

    static Map<String, String> keyValues(byte[] bytes) {
        String[] lines = new String(bytes, StandardCharsets.UTF_8).split("\r?\n");
        if (lines.length == 0 || !LATEST_HEADER.equals(lines[0].trim())) {
            throw new IllegalArgumentException("not an icupdater latest file");
        }
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (int i = 1; i < lines.length; i++) {
            int sp = lines[i].indexOf(' ');
            if (sp > 0) {
                out.put(lines[i].substring(0, sp), lines[i].substring(sp + 1).trim());
            }
        }
        return out;
    }

    private static String megabytes(long bytes) {
        return bytes < (1 << 20) ? "under 1 MB" : (bytes + (1 << 19)) / (1 << 20) + " MB";
    }

    private void log(String text) {
        log(work, text);
    }

    static void log(File work, String text) {
        System.out.println("[icupdater] " + text);
        try {
            File f = new File(work, "updater.log");
            if (f.length() > 300000L) {
                f.delete();
            }
            String line = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()) + " " + text + "\n";
            Files.write(f.toPath(), line.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (Exception e) {
            // the log is a convenience
        }
    }
}
