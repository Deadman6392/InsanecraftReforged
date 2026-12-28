package icupdater;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * The signature on {@code latest.txt}. The private key stays on the release machine; the public key is built into the
 * jar ({@code icupdater/public.der}). Everything else the updater downloads is checked by a SHA-256 that the signed
 * file vouches for, so the files may sit on any host and travel over plain http.
 *
 * <pre>
 * java -cp icupdater.jar icupdater.Sign keygen private.der public.der
 * java -cp icupdater.jar icupdater.Sign sign private.der latest.txt latest.sig
 * </pre>
 */
public final class Sign {
    private Sign() {
    }

    static boolean verify(byte[] data, byte[] base64Signature) {
        try {
            InputStream in = Sign.class.getResourceAsStream("/icupdater/public.der");
            if (in == null) {
                return false;
            }
            byte[] der;
            try {
                der = Files2.readAll(in, 1 << 16);
            } finally {
                in.close();
            }
            PublicKey key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
            Signature s = Signature.getInstance("SHA256withRSA");
            s.initVerify(key);
            s.update(data);
            return s.verify(Base64.getMimeDecoder().decode(base64Signature));
        } catch (Exception e) {
            return false;
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 3 && args[0].equals("keygen")) {
            File priv = new File(args[1]);
            if (priv.exists()) {
                throw new IllegalStateException(priv + " exists; a new key would lock every installed updater out");
            }
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(3072);
            KeyPair pair = gen.generateKeyPair();
            Files.write(priv.toPath(), pair.getPrivate().getEncoded());
            Files.write(new File(args[2]).toPath(), pair.getPublic().getEncoded());
            System.out.println("key pair written");
        } else if (args.length == 4 && args[0].equals("sign")) {
            byte[] der = Files.readAllBytes(new File(args[1]).toPath());
            Signature s = Signature.getInstance("SHA256withRSA");
            s.initSign(KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der)));
            s.update(Files.readAllBytes(new File(args[2]).toPath()));
            Files.write(new File(args[3]).toPath(), Base64.getEncoder().encode(s.sign()));
            System.out.println("signed " + args[2]);
        } else {
            System.out.println("usage: keygen <private.der> <public.der> | sign <private.der> <file> <signature out>");
            System.exit(2);
        }
    }
}
