package com.productwarehouse;

import com.productwarehouse.config.AppProperties;
import com.productwarehouse.shop.service.CredentialCipher;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CredentialCipherTest {

    private static CredentialCipher cipher(String masterKey) {
        AppProperties properties = new AppProperties();
        properties.getWechat().setCredentialKey(masterKey);
        return new CredentialCipher(properties);
    }

    @Test
    void encryptsAndDecryptsWithFreshRandomNonces() {
        CredentialCipher cipher = cipher("unit-test-master-key-0123456789");
        String secret = "0123456789abcdef0123456789ABCDEF";

        String first = cipher.encrypt(secret);
        String second = cipher.encrypt(secret);

        assertThat(first).startsWith("v1:").isNotEqualTo(second).doesNotContain(secret);
        assertThat(cipher.decrypt(first)).isEqualTo(secret);
        assertThat(cipher.decrypt(second)).isEqualTo(secret);
    }

    @Test
    void rejectsTamperedOrForeignCiphertext() {
        CredentialCipher writer = cipher("unit-test-master-key-0123456789");
        CredentialCipher other = cipher("another-master-key-9876543210");
        String envelope = writer.encrypt("token-value");
        char flipped = envelope.charAt(envelope.length() - 1) == 'A' ? 'B' : 'A';
        String tampered = envelope.substring(0, envelope.length() - 1) + flipped;

        assertThatThrownBy(() -> writer.decrypt(tampered)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> other.decrypt(envelope)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> writer.decrypt("plain-text")).isInstanceOf(IllegalStateException.class);
    }
}
