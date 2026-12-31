package com.productwarehouse.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;

/** Orchestrates staging schema creation, backup, copy, verification and the atomic table swap. */
public final class MigrationRunner {
    public static final String TOOL_VERSION = "1.0.0";
    private final Options options;
    private final Endpoints.PgSource source;
    private final Endpoints.MyTarget target;
    private final Report report;
    private final Path backupDir;

    public MigrationRunner(Options options, Endpoints.PgSource source, Endpoints.MyTarget target, Report report, Path backupDir) {
        this.options = options;
        this.source = source;
        this.target = target;
        this.report = report;
        this.backupDir = backupDir;
    }

    public void run() throws Exception {
        String lockName = "pw_migration_" + target.database();
        if (lockName.length() > 64) {
            lockName = lockName.substring(0, 64);
        }
        try (Connection admin = DriverManager.getConnection(target.adminJdbcUrl(), target.adminUser(), target.adminPassword())) {
            report.targetServerVersion = Schema.mysqlServerVersion(admin);
            System.out.println("[INFO] MySQL target server " + report.targetServerVersion + " at " + target.host() + ":" + target.port());
            acquireLock(admin, lockName);
            try {
                executeMigration(admin);
            } finally {
                releaseLock(admin, lockName);
            }
        }
    }

    private void executeMigration(Connection admin) throws Exception {
        String staging = stagingName(target.database());
        boolean stagingExists = false;
        try {
            boolean targetExists = Schema.schemaExists(admin, target.database());
            long targetTableCount = targetExists ? Schema.mysqlBaseTables(admin, target.database()).size() : 0;
            report.targetWasNonEmpty = targetTableCount > 0;
            System.out.println("[INFO] target database " + target.database() + ": " + (targetExists ? "exists, base tables=" + targetTableCount : "absent")
                    + (options.replaceTarget ? " (--replace-target)" : ""));
            if (targetTableCount > 0 && !options.replaceTarget) {
                System.out.println("[INFO] target is not empty; it will be compared with the source snapshot after backup: identical => ALREADY_MIGRATED, different => refused");
            }

            if (Schema.schemaExists(admin, staging)) {
                throw new MigrationException("Temporary staging database already exists: " + staging + " (remove it manually or retry)");
            }
            createDatabase(admin, staging);
            stagingExists = true;
            report.stagingDatabase = staging;
            System.out.println("[STAGING] created database " + staging + " (utf8mb4 / utf8mb4_0900_as_cs)");

            // 1) Initialize the MySQL target schema with the real backend Flyway migrations.
            String location = options.migrationsDir != null
                    ? "filesystem:" + options.migrationsDir.toAbsolutePath().normalize()
                    : "classpath:db/migration/mysql";
            System.out.println("[FLYWAY] migrating staging schema using " + location);
            Flyway flyway = Flyway.configure()
                    .dataSource(target.dbJdbcUrl(staging), target.adminUser(), target.adminPassword())
                    .locations(location)
                    .cleanDisabled(true)
                    .validateMigrationNaming(true)
                    .load();
            MigrateResult mr = flyway.migrate();
            System.out.println("[FLYWAY] migrationsExecuted=" + mr.migrationsExecuted + " targetSchemaVersion=" + mr.targetSchemaVersion);
            List<String> expectedFlyway = Schema.mysqlFlywayVersions(admin, staging);
            if (expectedFlyway.isEmpty()) {
                throw new MigrationException("Flyway produced no schema history in staging database " + staging);
            }
            List<Schema.Table> tables = Schema.readMysqlBusinessSchema(admin, staging);
            if (tables.isEmpty()) {
                throw new MigrationException("No business tables found in staging database " + staging + " after Flyway migration");
            }
            report.tables = tables;
            List<Schema.ForeignKey> fks = Schema.mysqlForeignKeys(admin, staging);
            int totalTables = Schema.mysqlBaseTables(admin, staging).size();
            System.out.println("[SCHEMA] business tables=" + tables.size() + " total tables incl. flyway=" + totalTables
                    + " foreignKeys=" + fks.size() + " flywayVersions=" + expectedFlyway);

            // 2) Read the old PostgreSQL installation through a read-only REPEATABLE READ snapshot.
            try (Connection pg = openPgSnapshot(source)) {
                report.sourceServerVersion = pg.getMetaData().getDatabaseProductVersion();
                System.out.println("[INFO] PostgreSQL source server " + report.sourceServerVersion + " at " + source.host() + ":" + source.port() + " (read-only snapshot)");
                Schema.SchemaDiff diff = Schema.mergeAndValidatePg(pg, tables, report.warnings);
                report.targetOnlyTables = diff.targetOnlyTables;
                report.targetOnlyColumns = diff.targetOnlyColumns;
                System.out.println("[SCHEMA] source/target compatibility check passed for " + tables.size() + " source business tables; warnings=" + report.warnings.size());
                if (!diff.targetOnlyTables.isEmpty()) {
                    System.out.println("[SCHEMA] target-only official tables (must stay empty, not copied): " + diff.targetOnlyTables);
                    for (String name : diff.targetOnlyTables) {
                        long rows = Schema.mysqlRowCount(admin, staging, name);
                        if (rows > 0) {
                            throw new MigrationException("Target-only official table " + name + " is not empty in staging schema " + staging
                                    + " (rows=" + rows + "); refusing because newly introduced official tables must remain empty");
                        }
                    }
                }
                for (Schema.TargetOnlyColumn c : diff.targetOnlyColumns) {
                    System.out.println("[SCHEMA] target-only column omitted from copy, MySQL supplies "
                            + (c.generated ? "generated value" : c.nullable && !c.hasDefault ? "NULL" : "default")
                            + ": " + c.table + "." + c.column + " " + c.mysqlType
                            + (c.hasDefault ? " DEFAULT " + c.defaultValue : "") + (c.generated ? " (generated)" : ""));
                }
                for (String w : report.warnings) {
                    System.out.println("[WARN] " + w);
                }

                // 3) Complete backup of every business table in the snapshot, with canonical checksums.
                Backup.Result backup = Backup.export(pg, tables, backupDir, source);
                report.backup = backup;
                report.backupDirectory = backupDir;

                // 4) If the target already has tables and --replace-target was not given, accept only an exact match (idempotent rerun).
                if (report.targetWasNonEmpty && !options.replaceTarget) {
                    boolean sameTables = Schema.mysqlBaseTables(admin, target.database()).equals(Schema.mysqlBaseTables(admin, staging));
                    Verifier.Result existing = Verifier.verify(admin, target.database(), tables, fks, false, expectedFlyway, diff.targetOnlyTables);
                    report.verification = existing;
                    if (sameTables && existing.passed) {
                        System.out.println("[INFO] target database " + target.database() + " already matches the source snapshot (rows, checksums, foreign keys, Flyway, empty target-only tables); nothing to do");
                        report.status = "ALREADY_MIGRATED";
                        cleanupStaging(admin, staging);
                        stagingExists = false;
                        report.stagingDatabase = null;
                        return;
                    }
                    String reason = existing.failures.isEmpty() ? "the set of tables differs" : String.join("; ", existing.failures);
                    throw new MigrationException("Target database " + target.database() + " is not empty and does not match the source snapshot (" + reason
                            + "); refusing to modify it. Use an empty target database, or repeat with --replace-target to drop and replace it (destructive).");
                }

                // 5) Copy all rows into the staging schema in one InnoDB transaction.
                System.out.println("[INFO] copying " + backup.rows() + " rows into staging database " + staging);
                long copied;
                try (Connection stage = DriverManager.getConnection(target.dbJdbcUrl(staging), target.adminUser(), target.adminPassword())) {
                    stage.setAutoCommit(false);
                    try {
                        copied = Copier.copy(pg, stage, tables, options.batchSize);
                        stage.commit();
                    } catch (Exception e) {
                        try {
                            stage.rollback();
                        } catch (SQLException ignored) {
                        }
                        throw e;
                    }
                }
                System.out.println("[COPY] committed rows=" + copied);

                // 6) Set AUTO_INCREMENT to the source sequence's next value (never below MAX(id)+1).
                for (Schema.Table t : tables) {
                    if (t.autoIncColumn != null) {
                        exec(admin, "ALTER TABLE " + Schema.q(staging) + "." + Schema.q(t.name) + " AUTO_INCREMENT = " + t.expectedNextAutoInc);
                    }
                }
                System.out.println("[INFO] AUTO_INCREMENT values applied on staging schema");

                // 7) Strict verification on staging before anything becomes visible.
                System.out.println("[INFO] verifying staging database (row counts, canonical checksums, AUTO_INCREMENT, foreign keys, Flyway)");
                Verifier.Result stagingResult = Verifier.verify(admin, staging, tables, fks, true, expectedFlyway, diff.targetOnlyTables);
                report.verification = stagingResult;
                if (!stagingResult.passed) {
                    throw new MigrationException("Staging verification failed; target database was not modified: " + String.join("; ", stagingResult.failures));
                }
                System.out.println("[VERIFY] staging PASS tables=" + tables.size() + " rows=" + stagingResult.totalRows
                        + " fkConstraints=" + stagingResult.foreignKeysChecked + " orphans=" + stagingResult.orphanRows
                        + " uniqueIndexes=" + stagingResult.uniqueIndexes
                        + " targetOnlyTablesEmpty=" + stagingResult.targetOnlyTablesEmpty + " targetOnlyTables=" + diff.targetOnlyTables.size());

                // 8) Atomic cutover. The existing target is destroyed only here, only after staging passed verification,
                //    and only when --replace-target was explicitly supplied.
                if (options.replaceTarget && Schema.schemaExists(admin, target.database())) {
                    System.out.println("[WARN] --replace-target: dropping existing target database " + target.database());
                    exec(admin, "DROP DATABASE " + Schema.q(target.database()));
                    report.replacedTarget = true;
                }
                if (!Schema.schemaExists(admin, target.database())) {
                    createDatabase(admin, target.database());
                    System.out.println("[SWAP] created target database " + target.database());
                } else {
                    String coll = Schema.databaseCollation(admin, target.database());
                    if (!"utf8mb4_0900_as_cs".equals(coll)) {
                        System.out.println("[SWAP] target database is empty; setting default collation utf8mb4_0900_as_cs (was " + coll + ")");
                        exec(admin, "ALTER DATABASE " + Schema.q(target.database()) + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_cs");
                    }
                }
                List<String> moveTables = Schema.mysqlBaseTables(admin, staging);
                if (moveTables.size() != totalTables) {
                    throw new MigrationException("Staging table set changed unexpectedly before swap");
                }
                StringBuilder rename = new StringBuilder("RENAME TABLE ");
                for (int i = 0; i < moveTables.size(); i++) {
                    if (i > 0) rename.append(", ");
                    rename.append(Schema.q(staging)).append('.').append(Schema.q(moveTables.get(i)))
                            .append(" TO ").append(Schema.q(target.database())).append('.').append(Schema.q(moveTables.get(i)));
                }
                exec(admin, rename.toString());
                System.out.println("[SWAP] moved " + moveTables.size() + " tables atomically into " + target.database());
                cleanupStaging(admin, staging);
                stagingExists = false;
                report.stagingDatabase = null;

                // 9) Re-verify the final target database.
                Verifier.Result finalResult = Verifier.verify(admin, target.database(), tables, fks, true, expectedFlyway, diff.targetOnlyTables);
                report.verification = finalResult;
                if (!finalResult.passed) {
                    throw new MigrationException("Post-swap verification failed: " + String.join("; ", finalResult.failures)
                            + ". Target data was left in place for investigation; source database and backup are untouched.");
                }
                report.status = "SUCCESS";
                System.out.println("[VERIFY] final target PASS tables=" + tables.size() + " rows=" + finalResult.totalRows);
            }
        } catch (Exception e) {
            if (stagingExists) {
                try {
                    cleanupStaging(admin, staging);
                    report.stagingDatabase = null;
                } catch (SQLException ce) {
                    report.addWarning("Could not drop staging database " + staging + ": " + ce.getMessage());
                    System.out.println("[WARN] could not drop staging database " + staging + ": " + ce.getMessage());
                }
            }
            throw e;
        }
    }

    private static void cleanupStaging(Connection admin, String staging) throws SQLException {
        exec(admin, "DROP DATABASE IF EXISTS " + Schema.q(staging));
        System.out.println("[CLEANUP] dropped staging database " + staging);
    }

    private static void createDatabase(Connection admin, String name) throws SQLException {
        exec(admin, "CREATE DATABASE " + Schema.q(name) + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_cs");
    }

    private static void exec(Connection c, String sql) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }

    private static String stagingName(String targetDb) {
        String base = targetDb.length() > 48 ? targetDb.substring(0, 48) : targetDb;
        byte[] rnd = new byte[4];
        new SecureRandom().nextBytes(rnd);
        return base + "__mig_" + HexFormat.of().formatHex(rnd);
    }

    private static void acquireLock(Connection admin, String name) throws SQLException {
        try (PreparedStatement ps = admin.prepareStatement("SELECT GET_LOCK(?, 15)")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                Object v = rs.getObject(1);
                if (!(v instanceof Number n) || n.intValue() != 1) {
                    throw new MigrationException("Could not acquire migration lock '" + name + "' (another migration for this target is running)");
                }
            }
        }
    }

    private static void releaseLock(Connection admin, String name) {
        try (PreparedStatement ps = admin.prepareStatement("SELECT RELEASE_LOCK(?)")) {
            ps.setString(1, name);
            ps.executeQuery().close();
        } catch (SQLException ignored) {
        }
    }

    public static Connection openPgSnapshot(Endpoints.PgSource source) throws SQLException {
        Properties props = new Properties();
        props.setProperty("user", source.user());
        props.setProperty("password", source.password());
        props.setProperty("readOnly", "true");
        props.setProperty("connectTimeout", "10");
        props.setProperty("ApplicationName", "pw_mysql_migration");
        props.setProperty("options", "-c default_transaction_read_only=on -c timezone=UTC -c application_name=pw_mysql_migration");
        Connection c = DriverManager.getConnection(source.jdbcUrl(), props);
        try {
            c.setAutoCommit(false);
            c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            try {
                c.setReadOnly(true);
            } catch (SQLException ignored) {
                // default_transaction_read_only=on is already enforced by the server via startup options.
            }
            return c;
        } catch (SQLException e) {
            try {
                c.close();
            } catch (SQLException ignored) {
            }
            throw e;
        }
    }
}
