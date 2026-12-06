package com.ash.nfcreader;

import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Format v1: "AKENC1" | salt(16) | nonce(12) | AES-256-GCM(ciphertext+16-byte tag).
 *  Key = PBKDF2-HMAC-SHA256(password, salt, 200000 iterations, 256 bit). Magic is used as GCM AAD. */
final class Crypto {
    static final byte[] MAGIC = {'A', 'K', 'E', 'N', 'C', '1'};
    static final int ITER = 200000;
    static final String MIME = "application/vnd.ash.nfcenc";

    static boolean isEnc(byte[] d) {
        if (d == null || d.length < MAGIC.length + 28 + 16) return false;
        for (int i = 0; i < MAGIC.length; i++) if (d[i] != MAGIC[i]) return false;
        return true;
    }

    private static SecretKeySpec key(char[] pw, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pw, salt, ITER, 256);
        byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        spec.clearPassword();
        return new SecretKeySpec(k, "AES");
    }

    static byte[] encrypt(byte[] pt, char[] pw) throws Exception {
        SecureRandom r = new SecureRandom();
        byte[] salt = new byte[16], nonce = new byte[12];
        r.nextBytes(salt); r.nextBytes(nonce);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key(pw, salt), new GCMParameterSpec(128, nonce));
        c.updateAAD(MAGIC);
        byte[] ct = c.doFinal(pt);
        byte[] out = new byte[MAGIC.length + 28 + ct.length];
        System.arraycopy(MAGIC, 0, out, 0, MAGIC.length);
        System.arraycopy(salt, 0, out, MAGIC.length, 16);
        System.arraycopy(nonce, 0, out, MAGIC.length + 16, 12);
        System.arraycopy(ct, 0, out, MAGIC.length + 28, ct.length);
        return out;
    }

    /** Returns null if the password is wrong or data was changed. */
    static byte[] decrypt(byte[] d, char[] pw) {
        try {
            byte[] salt = new byte[16], nonce = new byte[12];
            System.arraycopy(d, MAGIC.length, salt, 0, 16);
            System.arraycopy(d, MAGIC.length + 16, nonce, 0, 12);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(pw, salt), new GCMParameterSpec(128, nonce));
            c.updateAAD(MAGIC);
            return c.doFinal(d, MAGIC.length + 28, d.length - MAGIC.length - 28);
        } catch (Exception e) { return null; }
    }
}
