package com.productwarehouse.migration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.stream.Stream;

/** Exports a consistent, read-only snapshot of the PostgreSQL source to JSONL + manifest. */
public final class Backup {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private Backup() {
    }

    public record Result(Path directory, Path manifest, int tables, long rows, long bytes, String manifestSha256) {
    }

    public static Result export(Connection pg, List<Schema.Table> tables, Path backupDir, Endpoints.PgSource source) throws SQLException, IOException {
        prepareDirectory(backupDir);
        Path dataDir = backupDir.resolve("data");
        Files.createDirectories(dataDir);
        String createdAt = Instant.now().toString();
        long totalRows = 0;
        long totalBytes = 0;

        for (Schema.Table t : tables) {
            Path file = dataDir.resolve(t.name + ".jsonl");
            Path rel = Path.of("data", t.name + ".jsonl");
            MessageDigest fileDigest = sha256();
            Canonical.RowDigest rowDigest = new Canonical.RowDigest();
            long rows = 0;
            long bytes = 0;
            String firstPk = null;
            String lastPk = null;

            StringBuilder select = new StringBuilder("SELECT ");
            for (int i = 0; i < t.columns.size(); i++) {
                if (i > 0) select.append(", ");
                select.append(Schema.qp(t.columns.get(i).name));
            }
            select.append(" FROM \"public\".").append(Schema.qp(t.name)).append(" ORDER BY ").append(Canonical.pgOrderBy(t));

            try (Statement st = pg.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
                st.setFetchSize(1000);
                try (ResultSet rs = st.executeQuery(select.toString());
                     OutputStream rawOut = Files.newOutputStream(file);
                     BufferedOutputStream out = new BufferedOutputStream(rawOut, 1 << 16)) {
                    while (rs.next()) {
                        ObjectNode node = MAPPER.createObjectNode();
                        for (Schema.Column c : t.columns) {
                            putBackupValue(node, rs, c);
                        }
                        byte[] line = (MAPPER.writeValueAsString(node) + "\n").getBytes(StandardCharsets.UTF_8);
                        out.write(line);
                        fileDigest.update(line);
                        bytes += line.length;
                        Canonical.digestPgRow(rowDigest, rs, t);
                        rows++;
                        String pk = pkString(rs, t);
                        if (firstPk == null) {
                            firstPk = pk;
                        }
                        lastPk = pk;
                    }
                    out.flush();
                }
            }
            t.backupFile = rel.toString().replace('\\', '/');
            t.backupBytes = bytes;
            t.backupFileSha256 = Canonical.hex(fileDigest.digest());
            t.sourceRows = rows;
            t.sourceDigest = rowDigest.finish();
            t.pkFirst = firstPk;
            t.pkLast = lastPk;
            totalRows += rows;
            totalBytes += bytes;
            System.out.println("[BACKUP] " + t.name + " rows=" + rows + " bytes=" + bytes + " sha256=" + t.sourceDigest);
        }

        ObjectNode manifest = MAPPER.createObjectNode();
        manifest.put("formatVersion", 1);
        manifest.put("tool", "product-warehouse-migration-tool " + MigrationRunner.TOOL_VERSION);
        manifest.put("createdAt", createdAt);
        ObjectNode src = manifest.putObject("source");
        src.put("host", source.host());
        src.put("port", source.port());
        src.put("database", source.database());
        src.put("user", source.user());
        src.put("snapshot", "PostgreSQL REPEATABLE READ, read-only transaction (SET default_transaction_read_only=on)");
        ArrayNode notes = manifest.putArray("jsonlNotes");
        notes.add("Each data/<table>.jsonl line is one row as a JSON object; key order is the MySQL target column order.");
        notes.add("json/jsonb columns are stored as their JSON text string; SQL NULL is JSON null, a JSON null value is the string \"null\".");
        notes.add("timestamptz values are UTC instants in ISO-8601 (Database stores UTC wall-clock in DATETIME(6)); timestamp without time zone is interpreted as UTC.");
        notes.add("numeric/decimal values are JSON numbers; bytea/blob values are Base64 strings; booleans are true/false.");
        notes.add("manifest.tables[].contentSha256 is the canonical row digest used to verify the MySQL target; fileSha256 hashes the JSONL file bytes.");
        ArrayNode arr = manifest.putArray("tables");
        for (Schema.Table t : tables) {
            ObjectNode tn = arr.addObject();
            tn.put("name", t.name);
            tn.put("file", t.backupFile);
            tn.put("rows", t.sourceRows);
            tn.put("bytes", t.backupBytes);
            tn.put("fileSha256", t.backupFileSha256);
            tn.put("contentSha256", t.sourceDigest);
            tn.put("pkFirst", t.pkFirst);
            tn.put("pkLast", t.pkLast);
            ArrayNode pk = tn.putArray("primaryKey");
            t.pk.forEach(pk::add);
            if (t.autoIncColumn != null) {
                ObjectNode ai = tn.putObject("autoIncrement");
                ai.put("column", t.autoIncColumn);
                ai.put("expectedNext", t.expectedNextAutoInc);
            }
            ArrayNode cols = tn.putArray("columns");
            for (Schema.Column c : t.columns) {
                ObjectNode cn = cols.addObject();
                cn.put("name", c.name);
                cn.put("postgresType", c.pgType);
                cn.put("mysqlType", c.myColumnType);
            }
        }
        ObjectNode totals = manifest.putObject("totals");
        totals.put("tables", tables.size());
        totals.put("rows", totalRows);
        totals.put("bytes", totalBytes);

        Path manifestPath = backupDir.resolve("manifest.json");
        byte[] manifestBytes = MAPPER.writerWithDefaultPrettyPrinter().writeValueAsBytes(manifest);
        Files.write(manifestPath, manifestBytes);
        String manifestSha = Canonical.hex(sha256().digest(manifestBytes));
        System.out.println("[BACKUP] complete directory=" + backupDir.toAbsolutePath() + " tables=" + tables.size() + " rows=" + totalRows + " bytes=" + totalBytes);
        return new Result(backupDir, manifestPath, tables.size(), totalRows, totalBytes, manifestSha);
    }

    private static void putBackupValue(ObjectNode node, ResultSet rs, Schema.Column c) throws SQLException {
        String my = c.myType;
        switch (my) {
            case "bigint" -> {
                long v = rs.getLong(c.name);
                if (rs.wasNull()) node.putNull(c.name); else node.put(c.name, v);
            }
            case "int", "integer", "mediumint" -> {
                int v = rs.getInt(c.name);
                if (rs.wasNull()) node.putNull(c.name); else node.put(c.name, v);
            }
            case "smallint" -> {
                short v = rs.getShort(c.name);
                if (rs.wasNull()) node.putNull(c.name); else node.put(c.name, v);
            }
            case "tinyint" -> {
                if (c.sourceBoolean()) {
                    boolean v = rs.getBoolean(c.name);
                    if (rs.wasNull()) node.putNull(c.name); else node.put(c.name, v);
                } else {
                    int v = rs.getInt(c.name);
                    if (rs.wasNull()) node.putNull(c.name); else node.put(c.name, v);
                }
            }
            case "boolean" -> {
                boolean v = rs.getBoolean(c.name);
                if (rs.wasNull()) node.putNull(c.name); else node.put(c.name, v);
            }
            case "decimal", "numeric" -> {
                BigDecimal v = rs.getBigDecimal(c.name);
                if (v == null) node.putNull(c.name); else node.put(c.name, v);
            }
            case "varchar", "char", "text", "longtext", "mediumtext", "tinytext", "json" -> {
                String v = rs.getString(c.name);
                if (v == null) node.putNull(c.name); else node.put(c.name, v);
            }
            case "datetime", "timestamp" -> {
                String pg = c.pgType == null ? "" : c.pgType;
                if (pg.startsWith("timestamp with time zone")) {
                    OffsetDateTime v = rs.getObject(c.name, OffsetDateTime.class);
                    if (v == null) node.putNull(c.name); else node.put(c.name, v.toInstant().toString());
                } else if (pg.startsWith("timestamp")) {
                    LocalDateTime v = rs.getObject(c.name, LocalDateTime.class);
                    if (v == null) node.putNull(c.name); else node.put(c.name, v.toInstant(ZoneOffset.UTC).toString());
                } else if ("date".equals(pg)) {
                    LocalDate v = rs.getObject(c.name, LocalDate.class);
                    if (v == null) node.putNull(c.name); else node.put(c.name, v.toString());
                } else {
                    throw new MigrationException("Unsupported source type " + pg + " for datetime column " + c.name);
                }
            }
            case "date" -> {
                LocalDate v = rs.getObject(c.name, LocalDate.class);
                if (v == null) node.putNull(c.name); else node.put(c.name, v.toString());
            }
            case "time" -> {
                LocalTime v = rs.getObject(c.name, LocalTime.class);
                if (v == null) node.putNull(c.name); else node.put(c.name, v.toString());
            }
            case "double", "float" -> {
                double v = rs.getDouble(c.name);
                if (rs.wasNull()) node.putNull(c.name); else node.put(c.name, v);
            }
            case "longblob", "mediumblob", "blob", "tinyblob", "varbinary", "binary" -> {
                byte[] v = rs.getBytes(c.name);
                if (v == null) node.putNull(c.name); else node.put(c.name, Base64.getEncoder().encodeToString(v));
            }
            default -> throw new MigrationException("Unsupported type for backup: " + my + " (" + c.name + ")");
        }
    }

    private static String pkString(ResultSet rs, Schema.Table t) throws SQLException {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < t.pk.size(); i++) {
            if (i > 0) sb.append("|");
            String v = rs.getString(t.pk.get(i));
            sb.append(v == null ? "<null>" : v);
        }
        return sb.toString();
    }

    private static void prepareDirectory(Path dir) throws IOException {
        if (Files.exists(dir)) {
            if (!Files.isDirectory(dir)) {
                throw new MigrationException("Backup path exists and is not a directory: " + dir.toAbsolutePath());
            }
            boolean empty;
            try (Stream<Path> s = Files.list(dir)) {
                empty = s.findAny().isEmpty();
            }
            if (!empty) {
                throw new MigrationException("Backup directory is not empty (refusing to overwrite a previous backup): " + dir.toAbsolutePath());
            }
        } else {
            Files.createDirectories(dir);
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
