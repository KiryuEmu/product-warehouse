package com.productwarehouse.migration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Machine-readable migration report and human-readable summary. Never contains passwords. */
public final class Report {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public String status = "FAILED";
    public String error;
    public String startedAt = Instant.now().toString();
    public String finishedAt;
    public Endpoints.PgSource source;
    public Endpoints.MyTarget target;
    public String sourceServerVersion;
    public String targetServerVersion;
    public Backup.Result backup;
    public Path backupDirectory;
    public String stagingDatabase;
    public boolean targetWasNonEmpty;
    public boolean replacedTarget;
    public List<String> warnings = new ArrayList<>();
    public List<Schema.Table> tables = new ArrayList<>();
    public List<String> targetOnlyTables = new ArrayList<>();
    public List<Schema.TargetOnlyColumn> targetOnlyColumns = new ArrayList<>();
    public Verifier.Result verification;

    public void addWarning(String w) {
        if (w != null && !w.isBlank()) {
            warnings.add(w);
        }
    }

    public ObjectNode toJson() {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("tool", "product-warehouse-migration-tool");
        root.put("version", MigrationRunner.TOOL_VERSION);
        root.put("status", status);
        root.put("startedAt", startedAt);
        root.put("finishedAt", finishedAt);
        if (error != null) root.put("error", error); else root.putNull("error");
        if (source != null) {
            ObjectNode n = root.putObject("source");
            n.put("host", source.host());
            n.put("port", source.port());
            n.put("database", source.database());
            n.put("user", source.user());
            if (sourceServerVersion != null) n.put("serverVersion", sourceServerVersion);
            n.put("access", "read-only");
        }
        if (target != null) {
            ObjectNode n = root.putObject("target");
            n.put("host", target.host());
            n.put("port", target.port());
            n.put("database", target.database());
            n.put("user", target.user());
            n.put("adminUser", target.adminUser());
            if (targetServerVersion != null) n.put("serverVersion", targetServerVersion);
            n.put("databaseWasNonEmpty", targetWasNonEmpty);
            n.put("replacedByFlag", replacedTarget);
        }
        if (backup != null) {
            ObjectNode b = root.putObject("backup");
            b.put("directory", backup.directory().toAbsolutePath().toString());
            b.put("manifest", backup.manifest().toAbsolutePath().toString());
            b.put("manifestSha256", backup.manifestSha256());
            b.put("tables", backup.tables());
            b.put("rows", backup.rows());
            b.put("bytes", backup.bytes());
            ArrayNode bt = b.putArray("tables");
            for (Schema.Table t : tables) {
                ObjectNode tn = bt.addObject();
                tn.put("name", t.name);
                tn.put("file", t.backupFile);
                tn.put("rows", t.sourceRows);
                tn.put("bytes", t.backupBytes);
                tn.put("fileSha256", t.backupFileSha256);
                tn.put("contentSha256", t.sourceDigest);
                tn.put("pkFirst", t.pkFirst);
                tn.put("pkLast", t.pkLast);
            }
        } else if (backupDirectory != null) {
            ObjectNode b = root.putObject("backup");
            b.put("directory", backupDirectory.toAbsolutePath().toString());
            b.put("complete", false);
            b.put("note", "No completed backup manifest is associated with this run (the backup may not have started, or may have failed). Do not use this directory as a restore point.");
        }
        ObjectNode m = root.putObject("migration");
        m.put("stagingDatabase", stagingDatabase);
        m.put("tables", tables.size());
        m.put("targetOnlyTableCount", targetOnlyTables.size());
        m.put("targetOnlyColumnCount", targetOnlyColumns.size());
        m.put("rowsCopied", verification != null && !"ALREADY_MIGRATED".equals(status) ? verification.totalRows : (backup != null ? backup.rows() : 0));
        if (verification != null) {
            ObjectNode v = root.putObject("verification");
            v.put("passed", verification.passed);
            v.put("rowCountsEqual", verification.rowCountsEqual);
            v.put("checksumsEqual", verification.checksumsEqual);
            v.put("autoIncrementChecked", verification.autoIncrementChecked);
            v.put("autoIncrementEqual", verification.autoIncrementEqual);
            v.put("totalRows", verification.totalRows);
            v.put("uniqueIndexes", verification.uniqueIndexes);
            v.put("targetOnlyTablesEmpty", verification.targetOnlyTablesEmpty);
            ArrayNode tot = v.putArray("targetOnlyTables");
            for (Verifier.TargetOnlyTableResult tr : verification.targetOnlyTables) {
                ObjectNode tn = tot.addObject();
                tn.put("name", tr.name);
                tn.put("rows", tr.rows);
                tn.put("empty", tr.empty);
            }
            ObjectNode fk = v.putObject("foreignKeys");
            fk.put("passed", verification.foreignKeysPassed);
            fk.put("constraintsExpected", verification.foreignKeysChecked);
            fk.put("constraintsActual", verification.foreignKeyConstraintsActual);
            fk.put("orphanRows", verification.orphanRows);
            ObjectNode fl = v.putObject("flyway");
            fl.put("passed", verification.flywayPassed);
            ArrayNode vers = fl.putArray("versions");
            for (String ver : verification.flywayVersions) vers.add(ver);
            ArrayNode fails = v.putArray("failures");
            for (String f : verification.failures) fails.add(f);
            ArrayNode vt = v.putArray("tables");
            for (Schema.Table t : tables) {
                ObjectNode tn = vt.addObject();
                tn.put("name", t.name);
                tn.put("sourceRows", t.sourceRows);
                tn.put("targetRows", t.targetRows);
                tn.put("rowsEqual", t.rowsEqual);
                tn.put("sourceSha256", t.sourceDigest);
                tn.put("targetSha256", t.targetDigest);
                tn.put("contentEqual", t.digestEqual);
                tn.put("primaryKey", String.join(",", t.pk));
                tn.put("uniqueIndexes", t.uniqueIndexes);
                tn.put("pkFirst", t.pkFirst);
                tn.put("pkLast", t.pkLast);
                if (t.autoIncColumn != null) {
                    ObjectNode ai = tn.putObject("autoIncrement");
                    ai.put("column", t.autoIncColumn);
                    ai.put("expectedNext", t.expectedNextAutoInc);
                    if (t.targetAutoInc != null) ai.put("actualNext", t.targetAutoInc);
                    ai.put("equal", t.autoIncEqual);
                }
            }
        }
        ArrayNode toe = root.putArray("targetOnlyEmptyTables");
        for (String n : targetOnlyTables) toe.add(n);
        ArrayNode toc = root.putArray("targetOnlyColumns");
        for (Schema.TargetOnlyColumn c : targetOnlyColumns) {
            ObjectNode cn = toc.addObject();
            cn.put("table", c.table);
            cn.put("column", c.column);
            cn.put("mysqlType", c.mysqlType);
            cn.put("nullable", c.nullable);
            cn.put("hasDefault", c.hasDefault);
            if (c.defaultValue != null) cn.put("defaultValue", c.defaultValue); else cn.putNull("defaultValue");
            cn.put("generated", c.generated);
        }
        ArrayNode warns = root.putArray("warnings");
        for (String w : warnings) warns.add(w);
        return root;
    }

    public void write(Path reportPath) throws IOException {
        finishedAt = Instant.now().toString();
        Path parent = reportPath.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(reportPath, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(toJson()) + System.lineSeparator(), StandardCharsets.UTF_8);
    }

    public String summary(Path reportPath) {
        StringBuilder sb = new StringBuilder();
        String marker = switch (status) {
            case "SUCCESS" -> "[OK]";
            case "ALREADY_MIGRATED" -> "[OK]";
            default -> "[ERROR]";
        };
        sb.append(marker).append(" RESULT: ").append(status).append(System.lineSeparator());
        if (source != null) {
            sb.append("  source: ").append(source.display());
            if (sourceServerVersion != null) sb.append(" (PostgreSQL ").append(sourceServerVersion).append(")");
            sb.append(System.lineSeparator());
        }
        if (target != null) {
            sb.append("  target: ").append(target.display());
            if (targetServerVersion != null) sb.append(" (MySQL ").append(targetServerVersion).append(")");
            sb.append(System.lineSeparator());
        }
        if (backup != null) {
            sb.append("  backup: ").append(backup.directory().toAbsolutePath()).append(" (tables=").append(backup.tables())
                    .append(", rows=").append(backup.rows()).append(", bytes=").append(backup.bytes()).append(")").append(System.lineSeparator());
        }
        if (verification != null) {
            sb.append("  verification: ").append(verification.passed ? "PASS" : "FAIL")
                    .append(" tables=").append(tables.size())
                    .append(" rows=").append(verification.totalRows)
                    .append(" rowsEqual=").append(verification.rowCountsEqual)
                    .append(" checksumsEqual=").append(verification.checksumsEqual)
                    .append(" autoIncrementEqual=").append(verification.autoIncrementEqual)
                    .append(" (checked=").append(verification.autoIncrementChecked).append(")")
                    .append(" foreignKeys=").append(verification.foreignKeysPassed)
                    .append(" (checked=").append(verification.foreignKeysChecked).append(", orphans=").append(verification.orphanRows).append(")")
                    .append(" flyway=").append(verification.flywayPassed).append(" ").append(verification.flywayVersions)
                    .append(" uniqueIndexes=").append(verification.uniqueIndexes)
                    .append(" targetOnlyTablesEmpty=").append(verification.targetOnlyTablesEmpty)
                    .append(System.lineSeparator());
            for (String f : verification.failures) {
                sb.append("    failure: ").append(f).append(System.lineSeparator());
            }
        }
        if (!targetOnlyTables.isEmpty()) {
            sb.append("  target-only empty tables (not copied, must stay empty): ").append(targetOnlyTables).append(System.lineSeparator());
        }
        if (!targetOnlyColumns.isEmpty()) {
            sb.append("  target-only columns (filled by MySQL default/NULL/generated): ");
            for (int i = 0; i < targetOnlyColumns.size(); i++) {
                Schema.TargetOnlyColumn c = targetOnlyColumns.get(i);
                if (i > 0) sb.append(", ");
                sb.append(c.table).append('.').append(c.column).append(" [").append(c.mysqlType).append("]");
            }
            sb.append(System.lineSeparator());
        }
        if (error != null) {
            sb.append("  error: ").append(error).append(System.lineSeparator());
        }
        for (String w : warnings) {
            sb.append("  warning: ").append(w).append(System.lineSeparator());
        }
        if (reportPath != null) {
            sb.append("  report: ").append(reportPath.toAbsolutePath()).append(System.lineSeparator());
        }
        return sb.toString();
    }
}
