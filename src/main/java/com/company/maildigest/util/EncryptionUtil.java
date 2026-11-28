package com.company.maildigest.util;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-256-GCM encryption utility for storing IMAP passwords securely.
 *
 * - encrypt()  produces a single Base64 string:  nonce + ciphertext + authTag
 * - decrypt()  reverses the process using the same master key.
 *
 * The master key (ENCRYPTION_KEY) is read from the .env file via
 * System.getProperty("ENCRYPTION_KEY") set by SmartMailDigestApplication.
 */
public final class EncryptionUtil {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int KEY_SIZE = 256;
    private static final int GCM_IV_LENGTH = 12;   // 96-bit nonce (recommended)
    private static final int GCM_TAG_LENGTH = 128;  // 128-bit auth tag

    private EncryptionUtil() {}

    /**
     * Generate a random 256-bit master key and return it as Base64.
     * Run this once, copy the output into your .env as ENCRYPTION_KEY.
     *
     * Example:  java com.company.maildigest.util.EncryptionUtil
     */
    public static void main(String[] args) {
        try {
            if (args.length == 3 && "encrypt".equals(args[0])) {
                String encrypted = encrypt(args[1], args[2]);
                System.out.println(encrypted);
            } else if (args.length == 0) {
                String key = generateMasterKey();
                System.out.println("ENCRYPTION_KEY=" + key);
            } else {
                System.err.println("Usage:");
                System.err.println("  EncryptionUtil                         -> generate new master key");
                System.err.println("  EncryptionUtil encrypt <text> <key>    -> encrypt text");
                System.exit(1);
            }
        } catch (Exception e) {
            System.err.println("Failed: " + e.getMessage());
            System.exit(1);
        }
    }

    public static String generateMasterKey() throws Exception {
        KeyGenerator keyGen = KeyGenerator.getInstance("AES");
        keyGen.init(KEY_SIZE, new SecureRandom());
        SecretKey key = keyGen.generateKey();
        return Base64.getEncoder().encodeToString(key.getEncoded());
    }

    /**
     * Encrypt plaintext using AES-256-GCM.
     *
     * @param plaintext  the value to encrypt (e.g. IMAP password)
     * @param base64Key  the Base64-encoded master key from .env
     * @return Base64 string containing nonce + ciphertext + tag
     */
    public static String encrypt(String plaintext, String base64Key) throws Exception {
        byte[] keyBytes = Base64.getDecoder().decode(base64Key);
        SecretKey key = new SecretKeySpec(keyBytes, 0, keyBytes.length, "AES");

        byte[] nonce = new byte[GCM_IV_LENGTH];
        new SecureRandom().nextBytes(nonce);

        Cipher cipher = Cipher.getInstance(ALGORITHM);
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH, nonce));

        byte[] ciphertext = cipher.doFinal(plaintext.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        // Prepend nonce to ciphertext so we can decrypt later
        byte[] combined = new byte[nonce.length + ciphertext.length];
        System.arraycopy(nonce, 0, combined, 0, nonce.length);
        System.arraycopy(ciphertext, 0, combined, nonce.length, ciphertext.length);

        return Base64.getEncoder().encodeToString(combined);
    }

    /**
     * Decrypt a value produced by encrypt().
     *
     * @param encrypted  Base64 string (nonce + ciphertext + tag)
     * @param base64Key  the Base64-encoded master key from .env
     * @return the original plaintext
     */
    public static String decrypt(String encrypted, String base64Key) throws Exception {
        byte[] keyBytes = Base64.getDecoder().decode(base64Key);
        SecretKey key = new SecretKeySpec(keyBytes, 0, keyBytes.length, "AES");

        byte[] combined = Base64.getDecoder().decode(encrypted);

        // Extract nonce (first 12 bytes)
        byte[] nonce = new byte[GCM_IV_LENGTH];
        System.arraycopy(combined, 0, nonce, 0, nonce.length);

        // Rest is ciphertext + tag
        byte[] ciphertext = new byte[combined.length - nonce.length];
        System.arraycopy(combined, nonce.length, ciphertext, 0, ciphertext.length);

        Cipher cipher = Cipher.getInstance(ALGORITHM);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH, nonce));

        byte[] decrypted = cipher.doFinal(ciphertext);
        return new String(decrypted, java.nio.charset.StandardCharsets.UTF_8);
    }
}
