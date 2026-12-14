package com.monstertamers.auth.internal.persistence;

import com.monstertamers.auth.config.EmailEncryptionProperties;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

@Component
public class EmailCryptoService {

    static final String VERSION_PREFIX = "v1:";
    private static final int GCM_IV_LENGTH_BYTES = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;

    private final SecretKeySpec aesKey;
    private final SecretKeySpec hmacIvKey;

    public EmailCryptoService(EmailEncryptionProperties properties) {
        byte[] masterBytes = properties.emailKey().getBytes(StandardCharsets.UTF_8);
        this.aesKey = new SecretKeySpec(deriveKey(masterBytes, "email-aes-256-gcm"), "AES");
        this.hmacIvKey = new SecretKeySpec(deriveKey(masterBytes, "email-hmac-iv"), "HmacSHA256");
    }

    public String encrypt(String plaintextEmail) {
        if (plaintextEmail == null) {
            return null;
        }
        String normalized = plaintextEmail.trim().toLowerCase(Locale.ROOT);
        try {
            byte[] iv = deriveSyntheticIv(normalized);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] ciphertext = cipher.doFinal(normalized.getBytes(StandardCharsets.UTF_8));

            ByteBuffer buffer = ByteBuffer.allocate(iv.length + ciphertext.length);
            buffer.put(iv);
            buffer.put(ciphertext);
            return VERSION_PREFIX + Base64.getEncoder().encodeToString(buffer.array());
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to encrypt email address", ex);
        }
    }

    public String decrypt(String storedValue) {
        if (storedValue == null) {
            return null;
        }
        if (!storedValue.startsWith(VERSION_PREFIX)) {
            throw new IllegalStateException("Stored email value is missing expected encryption prefix");
        }
        try {
            byte[] combined = Base64.getDecoder().decode(storedValue.substring(VERSION_PREFIX.length()));
            if (combined.length <= GCM_IV_LENGTH_BYTES) {
                throw new IllegalStateException("Stored email ciphertext is truncated");
            }
            byte[] iv = Arrays.copyOfRange(combined, 0, GCM_IV_LENGTH_BYTES);
            byte[] ciphertext = Arrays.copyOfRange(combined, GCM_IV_LENGTH_BYTES, combined.length);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] plaintext = cipher.doFinal(ciphertext);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw new IllegalStateException("Failed to decrypt email address", ex);
        }
    }

    private byte[] deriveSyntheticIv(String normalizedEmail) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(hmacIvKey);
        byte[] digest = mac.doFinal(normalizedEmail.getBytes(StandardCharsets.UTF_8));
        return Arrays.copyOf(digest, GCM_IV_LENGTH_BYTES);
    }

    private static byte[] deriveKey(byte[] masterBytes, String context) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            sha256.update(context.getBytes(StandardCharsets.UTF_8));
            sha256.update((byte) ':');
            sha256.update(masterBytes);
            return sha256.digest();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }
}