package com.monstertamers.auth.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monstertamers.auth.config.EmailEncryptionProperties;
import org.junit.jupiter.api.Test;

class EmailCryptoServiceTest {

    private final EmailCryptoService crypto = new EmailCryptoService(
            new EmailEncryptionProperties("unit-test-email-encryption-key-32bytes!")
    );

    @Test
    void encryptsDeterministicallyAndDecryptsRoundTrip() {
        String encrypted1 = crypto.encrypt("  Tamer@Example.COM ");
        String encrypted2 = crypto.encrypt("tamer@example.com");

        assertThat(encrypted1)
                .startsWith("v1:")
                .doesNotContain("tamer")
                .doesNotContain("example.com")
                .isEqualTo(encrypted2);

        assertThat(crypto.decrypt(encrypted1)).isEqualTo("tamer@example.com");
    }

    @Test
    void producesDifferentCiphertextsForDifferentEmails() {
        String first = crypto.encrypt("alice@example.com");
        String second = crypto.encrypt("bob@example.com");

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void rejectsTamperedCiphertext() {
        String encrypted = crypto.encrypt("tamer@example.com");
        char lastChar = encrypted.charAt(encrypted.length() - 1);
        char flipped = lastChar == 'A' ? 'B' : 'A';
        String tampered = encrypted.substring(0, encrypted.length() - 1) + flipped;

        assertThatThrownBy(() -> crypto.decrypt(tampered))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsDecryptionWithWrongKey() {
        EmailCryptoService otherKeyCrypto = new EmailCryptoService(
                new EmailEncryptionProperties("different-email-encryption-key-32bytes!")
        );
        String encrypted = crypto.encrypt("tamer@example.com");

        assertThatThrownBy(() -> otherKeyCrypto.decrypt(encrypted))
                .isInstanceOf(IllegalStateException.class);
    }
}