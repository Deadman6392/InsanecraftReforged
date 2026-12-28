package icupdater;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The list of files one release of the pack consists of. Plain text, one entry a line, so that the game side and the
 * helper process read it with nothing but the JDK:
 *
 * <pre>
 * icupdater-manifest 2
 * version 1.1.5
 * pack &lt;id&gt; &lt;size&gt; &lt;address relative to the site, e.g. download/v1.1.5/files.pack&gt;
 * file &lt;sha256&gt; &lt;size&gt; &lt;pack id&gt; &lt;offset in the pack&gt; &lt;path with forward slashes, relative to the profile folder&gt;
 * delete &lt;path&gt;
 * </pre>
 *
 * A pack is the plain concatenation of files; the updater fetches the byte ranges it needs. A release's own pack
 * holds only the files that release added, older files stay in the packs of the releases that brought them.
 * A {@code delete} line names a file that is in no manifest but must go (leftovers of hand-made installs).
 */
final class Manifest {
    static final String HEADER = "icupdater-manifest 2";

    static final class Entry {
        final String sha;
        final long size;
        final String pack;
        final long offset;
        final String path;

        Entry(String sha, long size, String pack, long offset, String path) {
            this.sha = sha;
            this.size = size;
            this.pack = pack;
            this.offset = offset;
            this.path = path;
        }
    }

    String version = "?";
    /** Pack id to its address relative to the site. */
    final Map<String, String> packs = new LinkedHashMap<String, String>();
    final Map<String, Entry> files = new LinkedHashMap<String, Entry>();
    final List<String> deletes = new ArrayList<String>();

    static Manifest parse(byte[] bytes) {
        String[] lines = new String(bytes, StandardCharsets.UTF_8).split("\r?\n");
        if (lines.length == 0 || !HEADER.equals(lines[0].trim())) {
            throw new IllegalArgumentException("not an icupdater manifest");
        }
        Manifest m = new Manifest();
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            if (line.startsWith("version ")) {
                m.version = line.substring(8).trim();
            } else if (line.startsWith("file ")) {
                String[] p = line.split(" ", 6);
                if (p.length < 6 || !isSha(p[1]) || !m.packs.containsKey(p[3])) {
                    throw new IllegalArgumentException("bad manifest line " + (i + 1));
                }
                String path = checkPath(p[5]);
                long size = Long.parseLong(p[2]);
                long offset = Long.parseLong(p[4]);
                if (size < 0 || offset < 0) {
                    throw new IllegalArgumentException("bad manifest line " + (i + 1));
                }
                m.files.put(path, new Entry(p[1], size, p[3], offset, path));
            } else if (line.startsWith("pack ")) {
                String[] p = line.split(" ", 4);
                if (p.length < 4 || !p[3].matches("[A-Za-z0-9._/-]+") || p[3].contains("..") || p[3].startsWith("/")) {
                    throw new IllegalArgumentException("bad manifest line " + (i + 1));
                }
                m.packs.put(p[1], p[3]);
            } else if (line.startsWith("delete ")) {
                m.deletes.add(checkPath(line.substring(7)));
            } else if (!line.trim().isEmpty()) {
                throw new IllegalArgumentException("bad manifest line " + (i + 1));
            }
        }
        return m;
    }

    static boolean isSha(String s) {
        return s.matches("[0-9a-f]{64}");
    }

    /**
     * A path the updater is willing to write or delete: relative, inside the profile folder, and never a world, a
     * screenshot, the player's own settings or the updater's own working folder.
     */
    static String checkPath(String path) {
        if (path.isEmpty() || path.startsWith("/") || path.indexOf('\\') >= 0 || path.indexOf(':') >= 0) {
            throw new IllegalArgumentException("unsafe path: " + path);
        }
        String[] parts = path.split("/", -1);
        for (String part : parts) {
            if (part.isEmpty() || part.equals(".") || part.equals("..") || part.endsWith(" ") || part.endsWith(".")) {
                throw new IllegalArgumentException("unsafe path: " + path);
            }
        }
        String top = parts[0].toLowerCase(Locale.ROOT);
        if (top.equals("saves") || top.equals("screenshots") || top.equals("icupdater") || top.equals("options.txt")
                || top.equals("optionsof.txt") || top.equals("logs") || top.equals("crash-reports")) {
            throw new IllegalArgumentException("protected path: " + path);
        }
        return path;
    }

    static boolean isMod(String path) {
        return path.toLowerCase(Locale.ROOT).startsWith("mods/");
    }
}
