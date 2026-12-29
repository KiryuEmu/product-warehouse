package com.productwarehouse.common.util;

import java.security.SecureRandom;

/**
 * Small RFC 9562 UUIDv7 generator (48-bit Unix millisecond timestamp + random bits).
 * Used for network-visible identifiers that benefit from time ordering; never for
 * security decisions or authorization ordering.
 */
public final class UuidV7 {

    private static final SecureRandom RANDOM = new SecureRandom();

    private UuidV7() {
    }

    public static String next() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        long millis = System.currentTimeMillis() & 0x0000FFFFFFFFFFFFL;
        for (int i = 5; i >= 0; i--) {
            bytes[i] = (byte) (millis & 0xFF);
            millis >>>= 8;
        }
        bytes[6] = (byte) ((bytes[6] & 0x0F) | 0x70);
        bytes[8] = (byte) ((bytes[8] & 0x3F) | 0x80);
        StringBuilder builder = new StringBuilder(36);
        for (int i = 0; i < bytes.length; i++) {
            // 16 random bytes = 32 hex characters; hyphens go after bytes 4/6/8/10.
            if (i == 4 || i == 6 || i == 8 || i == 10) {
                builder.append('-');
            }
                // Byte is signed in Java: mask before formatting, otherwise negative
                // values print eight hex digits ("ffffff80") and break the UUID shape.
                builder.append(String.format("%02x", bytes[i] & 0xff));
        }
        return builder.toString();
    }
}
