package icupdater;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;

/** File helpers shared by the game side and the helper process. JDK only. */
final class Files2 {
    private Files2() {
    }

    static String sha256(File f) throws IOException {
        InputStream in = new FileInputStream(f);
        try {
            MessageDigest md = digest();
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            return hex(md.digest());
        } finally {
            in.close();
        }
    }

    static String sha256(byte[] b) {
        return hex(digest().digest(b));
    }

    static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) {
            sb.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        }
        return sb.toString();
    }

    static byte[] read(File f) throws IOException {
        return Files.readAllBytes(f.toPath());
    }

    static byte[] readAll(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1 << 14];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > limit) {
                throw new IOException("answer larger than " + limit + " bytes");
            }
        }
        return out.toByteArray();
    }

    /** True when the file already has this content. */
    static boolean matches(File f, Manifest.Entry e) {
        try {
            return f.isFile() && f.length() == e.size && sha256(f).equals(e.sha);
        } catch (IOException ex) {
            return false;
        }
    }

    /**
     * Puts a copy of {@code staged} at {@code target}: written beside it first and then moved over it, so a failure
     * (a jar the running game holds open) leaves the old file whole. False when it could not be done.
     */
    static boolean install(File staged, File target) {
        File tmp = new File(target.getPath() + ".icu-new");
        try {
            File dir = target.getAbsoluteFile().getParentFile();
            if (dir != null) {
                dir.mkdirs();
            }
            Files.copy(staged.toPath(), tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            tmp.delete();
            return false;
        }
    }

    /** True when the file is gone afterwards. */
    static boolean remove(File target) {
        if (!target.exists()) {
            return true;
        }
        if (target.isDirectory()) {
            return false;
        }
        return target.delete() || !target.exists();
    }

    static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                deleteTree(k);
            }
        }
        f.delete();
    }
}
