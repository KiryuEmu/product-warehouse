package com.productwarehouse.migration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class EnvFileTest {
    @TempDir
    Path tempDir;

    @Test
    void parsesBomCommentsExportQuotesAndEdgeSyntax() throws Exception {
        Path file = tempDir.resolve("legacy.env");
        String content = "\uFEFF# old installer environment\r\n"
                + "DB_URL=jdbc:postgresql://127.0.0.1:25432/management_system?currentSchema=public\r\n"
                + "POSTGRES_PASSWORD=\"p=ss#word with spaces\"\r\n"
                + "export DB_USERNAME='pw_admin'\r\n"
                + "EMPTY=\r\n"
                + "\r\n"
                + "  SPACED_KEY = plain value  \r\n"
                + "not a pair\r\n";
        Files.writeString(file, content, StandardCharsets.UTF_8);

        Map<String, String> values = EnvFile.load(file);

        assertEquals("jdbc:postgresql://127.0.0.1:25432/management_system?currentSchema=public", values.get("DB_URL"));
        // Only one level of matching surrounding quotes is removed; '=' and '#' inside the value survive.
        assertEquals("p=ss#word with spaces", values.get("POSTGRES_PASSWORD"));
        assertEquals("pw_admin", values.get("DB_USERNAME"));
        assertEquals("", values.get("EMPTY"));
        assertEquals("plain value", values.get("SPACED_KEY"));
        assertFalse(values.containsKey("not a pair"));
    }

    @Test
    void laterAssignmentsOverrideEarlierOnes() throws Exception {
        Path file = tempDir.resolve("override.env");
        Files.writeString(file, "KEY=first\nKEY='second'\n", StandardCharsets.UTF_8);
        assertEquals("second", EnvFile.load(file).get("KEY"));
    }
}
