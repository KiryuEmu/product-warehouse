package com.productwarehouse.migration;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Command line options. Passwords are never printed or written to reports. */
public final class Options {
    public Path sourceEnv;
    public Path targetEnv;
    public String sourceHost;
    public Integer sourcePort;
    public String sourceDb;
    public String sourceUser;
    public String sourcePassword;
    public Path sourcePasswordFile;
    public String targetHost;
    public Integer targetPort;
    public String targetDb;
    public String targetUser;
    public String targetPassword;
    public Path targetPasswordFile;
    public String targetAdminUser;
    public String targetAdminPassword;
    public Path targetAdminPasswordFile;
    public Path backupDir;
    public Path report;
    public Path migrationsDir;
    public boolean replaceTarget;
    public boolean debug;
    public boolean help;
    public int batchSize = 500;

    public static Options parse(String[] args) {
        Options o = new Options();
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            try {
                if ("--help".equals(a) || "-h".equals(a) || "/?".equals(a)) {
                    o.help = true;
                    continue;
                }
                if ("--replace-target".equals(a)) {
                    o.replaceTarget = true;
                    continue;
                }
                if ("--debug".equals(a)) {
                    o.debug = true;
                    continue;
                }
                if (!a.startsWith("--")) {
                    throw new IllegalArgumentException("unexpected argument: " + a);
                }
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("missing value for " + a);
                }
                String v = args[++i];
                switch (a) {
                    case "--source-env" -> o.sourceEnv = Path.of(v);
                    case "--target-env" -> o.targetEnv = Path.of(v);
                    case "--source-host" -> o.sourceHost = v;
                    case "--source-port" -> o.sourcePort = parsePort(v, a);
                    case "--source-db" -> o.sourceDb = v;
                    case "--source-user" -> o.sourceUser = v;
                    case "--source-password" -> o.sourcePassword = v;
                    case "--source-password-file" -> o.sourcePasswordFile = Path.of(v);
                    case "--target-host" -> o.targetHost = v;
                    case "--target-port" -> o.targetPort = parsePort(v, a);
                    case "--target-db" -> o.targetDb = v;
                    case "--target-user" -> o.targetUser = v;
                    case "--target-password" -> o.targetPassword = v;
                    case "--target-password-file" -> o.targetPasswordFile = Path.of(v);
                    case "--target-admin-user" -> o.targetAdminUser = v;
                    case "--target-admin-password" -> o.targetAdminPassword = v;
                    case "--target-admin-password-file" -> o.targetAdminPasswordFile = Path.of(v);
                    case "--backup-dir" -> o.backupDir = Path.of(v);
                    case "--report" -> o.report = Path.of(v);
                    case "--migrations" -> o.migrationsDir = Path.of(v);
                    case "--batch-size" -> o.batchSize = parsePositiveInt(v, a);
                    default -> throw new IllegalArgumentException("unknown option: " + a);
                }
            } catch (IllegalArgumentException e) {
                errors.add(e.getMessage());
            }
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", errors));
        }
        return o;
    }

    private static int parsePort(String v, String option) {
        try {
            int p = Integer.parseInt(v);
            if (p < 1 || p > 65535) {
                throw new IllegalArgumentException(option + " must be 1..65535");
            }
            return p;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(option + " is not a valid port: " + v);
        }
    }

    private static int parsePositiveInt(String v, String option) {
        try {
            int n = Integer.parseInt(v);
            if (n < 1 || n > 10000) {
                throw new IllegalArgumentException(option + " must be 1..10000");
            }
            return n;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(option + " is not a valid integer: " + v);
        }
    }

    public static String usage() {
        return String.join(System.lineSeparator(),
                "Product Warehouse PostgreSQL -> MySQL migration tool",
                "",
                "Usage: migrate.ps1 -SourceEnv <old .env> -TargetEnv <new .env> [options]",
                "       java -jar product-warehouse-migration.jar [options]",
                "",
                "Connection options (explicit options override values from --*-env files):",
                "  --source-env <file>              Old v0.24.x .env (DB_URL=jdbc:postgresql://..., POSTGRES_*)",
                "  --target-env <file>              New v0.25.0 .env (DB_URL=jdbc:mysql://..., DB_USERNAME, DB_PASSWORD, DB_ADMIN_PASSWORD)",
                "  --source-host/--source-port/--source-db/--source-user   Explicit PostgreSQL source fields",
                "  --source-password-file <file>    File containing the source password (preferred; also env PW_MIGRATION_SOURCE_PASSWORD)",
                "  --source-password <pw>           Source password on the command line (visible in process list; avoid)",
                "  --target-host/--target-port/--target-db/--target-user   Explicit MySQL target fields",
                "  --target-password-file <file>    File containing the application DB user's password (or PW_MIGRATION_TARGET_PASSWORD)",
                "  --target-admin-user <user>       MySQL admin user used to create/swap databases (default: root)",
                "  --target-admin-password-file <file>  File containing the MySQL admin password (or PW_MIGRATION_TARGET_ADMIN_PASSWORD, or DB_ADMIN_PASSWORD from --target-env)",
                "  --target-admin-password <pw>     Inline admin password (visible in process list; avoid)",
                "",
                "Behaviour options:",
                "  --backup-dir <dir>               Backup directory (must be new/empty). Default: logs/migration-backups/<utc timestamp>",
                "  --report <file>                  JSON report path. Default: <backup-dir>/migration-report.json",
                "  --migrations <dir>               Override Flyway MySQL migrations directory (default: V1-V9 embedded in the tool)",
                "  --batch-size <n>                 JDBC batch size for inserts (default 500)",
                "  --replace-target                 Allow dropping an existing non-empty target database AFTER staging is verified",
                "  --debug                          Print stack traces on failure",
                "  --help                           Show this help",
                "",
                "Exit codes: 0 = success or target already migrated; 1 = failure (old source is never modified).");
    }
}
