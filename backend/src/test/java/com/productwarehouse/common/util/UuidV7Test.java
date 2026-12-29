package com.productwarehouse.common.util;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UuidV7Test {

    @Test
    void generatesUniqueCanonicalUuidStringsAcceptedByTheAgent() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            String value = UuidV7.next();
            assertEquals(36, value.length(), value);
            assertTrue(value.matches("^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$"), value);
            assertEquals(value, UUID.fromString(value).toString());
            assertTrue(seen.add(value));
        }
    }
}
