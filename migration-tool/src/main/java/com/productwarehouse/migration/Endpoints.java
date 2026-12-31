package com.productwarehouse.migration;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Resolves connection settings from CLI options, .env files and password files. Secrets stay in memory. */
public final class Endpoints {
    private Endpoints() {
    }

    public record PgSource(String host, int port, String database, String user, String password) {
        public String jdbcUrl() {
            return "jdbc:postgresql://" + host + ":" + port + "/" + database;
        }

        public String display() {
            return host + ":" + port + "/" + database + " (user " + user + ")";
        }
    }

    public record MyTarget(String host, int port, String database, String user, String password,
                           String adminUser, String adminPassword) {
        public String adminJdbcUrl() {
            return "jdbc:mysql://" + host + ":" + port + "/?useSSL=false&allowPublicKeyRetrieval=true"
                    + "&connectTimeout=10000&useUnicode=true&characterEncoding=utf8";
        }

        public String dbJdbcUrl(String db) {
            return "jdbc:mysql://" + host + ":" + port + "/" + db
                    + "?useUnicode=true&characterEncoding=utf8&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true"
                    + "&allowPublicKeyRetrieval=true&useSSL=false&rewriteBatchedStatements=true"
                    + "&useServerPrepStmts=true&connectTimeout=10000&socketTimeout=0";
        }

        public String display() {
            return host + ":" + port + "/" + database + " (user " + user + ", admin " + adminUser + ")";
        }
    }

    public static PgSource resolveSource(Options o) throws IOException {
        Map<String, String> env = o.sourceEnv != null ? EnvFile.load(o.sourceEnv) : Map.of();
        String host = o.sourceHost;
        Integer port = o.sourcePort;
        String db = o.sourceDb;
        String user = o.sourceUser;

        String url = env.get("DB_URL");
        if (url != null && !url.isBlank()) {
            JdbcParts jp = parseJdbc(url, "postgresql");
            if (jp != null) {
                if (host == null) host = jp.host;
                if (port == null && jp.port > 0) port = jp.port;
                if (db == null) db = jp.database;
            }
        }
        if (host == null) host = firstNonBlank(env.get("POSTGRES_HOST"), env.get("PGHOST"));
        if (host == null) host = "127.0.0.1";
        if (port == null) port = parsePortOrDefault(firstNonBlank(env.get("POSTGRES_PORT"), env.get("PGPORT")), 5432);
        if (db == null) db = firstNonBlank(env.get("POSTGRES_DB"), env.get("PGDATABASE"));
        if (user == null) user = firstNonBlank(env.get("POSTGRES_USER"), env.get("PGUSER"));
        String password = resolvePassword(o.sourcePasswordFile, o.sourcePassword, "PW_MIGRATION_SOURCE_PASSWORD",
                firstNonBlank(env.get("DB_PASSWORD"), env.get("POSTGRES_PASSWORD"), env.get("PGPASSWORD")),
                "source");
        if (db == null || db.isBlank() || user == null || user.isBlank() || password == null) {
            throw new IllegalArgumentException("PostgreSQL source is incomplete: provide --source-env (old .env) or explicit --source-host/--source-port/--source-db/--source-user and a password file/env var");
        }
        return new PgSource(host, port, db, user, password);
    }

    public static MyTarget resolveTarget(Options o) throws IOException {
        Map<String, String> env = o.targetEnv != null ? EnvFile.load(o.targetEnv) : Map.of();
        String host = o.targetHost;
        Integer port = o.targetPort;
        String db = o.targetDb;
        String user = o.targetUser;

        String url = env.get("DB_URL");
        if (url != null && !url.isBlank()) {
            JdbcParts jp = parseJdbc(url, "mysql");
            if (jp != null) {
                if (host == null) host = jp.host;
                if (port == null && jp.port > 0) port = jp.port;
                if (db == null) db = jp.database;
            }
        }
        if (host == null) host = firstNonBlank(env.get("DB_HOST"));
        if (host == null) host = "127.0.0.1";
        if (port == null) port = parsePortOrDefault(env.get("DB_PORT"), 3306);
        if (db == null) db = firstNonBlank(env.get("DB_NAME"), "product_warehouse");
        if (user == null) user = firstNonBlank(env.get("DB_USERNAME"));
        String password = resolvePassword(o.targetPasswordFile, o.targetPassword, "PW_MIGRATION_TARGET_PASSWORD",
                env.get("DB_PASSWORD"), "target");
        String adminUser = o.targetAdminUser != null && !o.targetAdminUser.isBlank()
                ? o.targetAdminUser : firstNonBlank(env.get("DB_ADMIN_USERNAME"), "root");
        String adminPassword = resolveOptionalPassword(o.targetAdminPasswordFile, o.targetAdminPassword,
                "PW_MIGRATION_TARGET_ADMIN_PASSWORD");
        if (adminPassword == null) {
            adminPassword = firstNonBlank(env.get("DB_ADMIN_PASSWORD"));
        }
        if (adminPassword == null && adminUser.equals(user)) {
            adminPassword = password;
        }
        if (user == null || user.isBlank() || password == null) {
            throw new IllegalArgumentException("MySQL target app credentials are incomplete: provide --target-env (new .env) or --target-user/--target-password-file");
        }
        if (adminPassword == null) {
            throw new IllegalArgumentException("MySQL admin password is missing: set DB_ADMIN_PASSWORD in the target .env, or use --target-admin-password-file / PW_MIGRATION_TARGET_ADMIN_PASSWORD");
        }
        if (!db.matches("[A-Za-z0-9_]{1,64}")) {
            throw new IllegalArgumentException("Target database name must match [A-Za-z0-9_]{1,64}: " + db);
        }
        if (!host.matches("[A-Za-z0-9_.:\\-\\[\\]]+")) {
            throw new IllegalArgumentException("Target host contains unsupported characters");
        }
        if (!adminUser.matches("[A-Za-z0-9_.\\-]+")) {
            throw new IllegalArgumentException("Target admin user contains unsupported characters");
        }
        return new MyTarget(host, port, db, user, password, adminUser, adminPassword);
    }

    private static String resolvePassword(Path file, String inline, String envVar, String fallback, String label) throws IOException {
        if (file != null && inline != null) {
            throw new IllegalArgumentException("Use either --" + label + "-password-file or --" + label + "-password, not both");
        }
        String p = resolveOptionalPassword(file, inline, envVar);
        if (p == null) {
            p = fallback;
        }
        return p;
    }

    private static String resolveOptionalPassword(Path file, String inline, String envVar) throws IOException {
        if (file != null && inline != null) {
            throw new IllegalArgumentException("Password file and inline password are mutually exclusive");
        }
        if (file != null) {
            return readPasswordFile(file);
        }
        if (inline != null) {
            return inline;
        }
        String env = System.getenv(envVar);
        if (env != null && !env.isEmpty()) {
            return env;
        }
        return null;
    }

    public static String readPasswordFile(Path file) throws IOException {
        String s = Files.readString(file, StandardCharsets.UTF_8);
        if (s.startsWith("\uFEFF")) {
            s = s.substring(1);
        }
        // Strip only line terminators so passwords that intentionally end with spaces stay intact.
        return s.replaceAll("(\\r?\\n)+$", "");
    }

    private record JdbcParts(String host, int port, String database) {
    }

    private static JdbcParts parseJdbc(String url, String scheme) {
        try {
            String trimmed = url.trim();
            if (!trimmed.startsWith("jdbc:" + scheme + ":")) {
                return null;
            }
            URI uri = URI.create(trimmed.substring(5));
            String host = uri.getHost();
            int port = uri.getPort();
            String path = uri.getPath();
            String db = path != null && path.length() > 1 ? path.substring(1) : null;
            return new JdbcParts(host, port, db);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int parsePortOrDefault(String value, int def) {
        if (value == null || value.isBlank()) {
            return def;
        }
        try {
            int p = Integer.parseInt(value.trim());
            return p >= 1 && p <= 65535 ? p : def;
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }
}
