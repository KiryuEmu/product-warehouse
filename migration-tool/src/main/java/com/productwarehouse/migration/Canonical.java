package com.productwarehouse.migration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;

/** Canonical value encoding shared by source backups and target verification. */
public final class Canonical {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HexFormat HEX = HexFormat.of();

    private Canonical() {
    }

    /** Semantic JSON canonical form: sorted object keys, normalized numbers, decoded/re-encoded strings. */
    public static String canonicalJson(String raw) {
        try {
            JsonNode node = MAPPER.readTree(raw);
            if (node == null) {
                throw new MigrationException("JSON value is empty");
            }
            StringBuilder sb = new StringBuilder();
            writeNode(node, sb);
            return sb.toString();
        } catch (JsonProcessingException e) {
            throw new MigrationException("Invalid JSON value: " + e.getOriginalMessage(), e);
        }
    }

    private static void writeNode(JsonNode node, StringBuilder sb) throws JsonProcessingException {
        if (node == null || node.isNull()) {
            sb.append("null");
        } else if (node.isObject()) {
            List<String> names = new ArrayList<>();
            node.fieldNames().forEachRemaining(names::add);
            Collections.sort(names);
            sb.append('{');
            boolean first = true;
            for (String name : names) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                sb.append(MAPPER.writeValueAsString(name)).append(':');
                writeNode(node.get(name), sb);
            }
            sb.append('}');
        } else if (node.isArray()) {
            sb.append('[');
            for (int i = 0; i < node.size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                writeNode(node.get(i), sb);
            }
            sb.append(']');
        } else if (node.isTextual()) {
            sb.append(MAPPER.writeValueAsString(node.textValue()));
        } else if (node.isNumber()) {
            sb.append(canonicalDecimal(node.decimalValue()));
        } else if (node.isBoolean()) {
            sb.append(node.booleanValue() ? "true" : "false");
        } else {
            sb.append(MAPPER.writeValueAsString(node.asText()));
        }
    }

    public static String canonicalDecimal(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        if (stripped.compareTo(BigDecimal.ZERO) == 0) {
            return "0";
        }
        return stripped.toPlainString();
    }

    public static String hex(byte[] bytes) {
        return HEX.formatHex(bytes);
    }

    public static final class RowDigest {
        private final MessageDigest md;

        public RowDigest() {
            try {
                md = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }

        public void field(String tag, String value) {
            fieldBytes(tag, value.getBytes(StandardCharsets.UTF_8));
        }

        public void fieldBytes(String tag, byte[] value) {
            md.update((byte) tag.charAt(0));
            int len = value.length;
            md.update((byte) (len >>> 24));
            md.update((byte) (len >>> 16));
            md.update((byte) (len >>> 8));
            md.update((byte) len);
            md.update(value);
        }

        public void nullField() {
            field("N", "");
        }

        public void endRow() {
            md.update((byte) '\n');
        }

        public String finish() {
            return hex(md.digest());
        }
    }

    public static void digestPgRow(RowDigest d, ResultSet rs, Schema.Table t) throws SQLException {
        for (int i = 0; i < t.columns.size(); i++) {
            Schema.Column c = t.columns.get(i);
            int idx = i + 1;
            String my = c.myType;
            switch (my) {
                case "bigint" -> {
                    long v = rs.getLong(idx);
                    if (rs.wasNull()) d.nullField(); else d.field("I", Long.toString(v));
                }
                case "int", "integer", "mediumint" -> {
                    int v = rs.getInt(idx);
                    if (rs.wasNull()) d.nullField(); else d.field("I", Integer.toString(v));
                }
                case "smallint" -> {
                    short v = rs.getShort(idx);
                    if (rs.wasNull()) d.nullField(); else d.field("I", Short.toString(v));
                }
                case "tinyint" -> {
                    if (c.sourceBoolean()) {
                        boolean v = rs.getBoolean(idx);
                        if (rs.wasNull()) d.nullField(); else d.field("B", v ? "1" : "0");
                    } else {
                        int v = rs.getInt(idx);
                        if (rs.wasNull()) d.nullField(); else d.field("I", Integer.toString(v));
                    }
                }
                case "boolean" -> {
                    boolean v = rs.getBoolean(idx);
                    if (rs.wasNull()) d.nullField(); else d.field("B", v ? "1" : "0");
                }
                case "decimal", "numeric" -> {
                    BigDecimal v = rs.getBigDecimal(idx);
                    if (v == null) d.nullField(); else d.field("D", canonicalDecimal(v));
                }
                case "varchar", "char", "text", "longtext", "mediumtext", "tinytext" -> {
                    String v = rs.getString(idx);
                    if (v == null) d.nullField(); else d.field("S", v);
                }
                case "json" -> {
                    String v = rs.getString(idx);
                    if (v == null) d.nullField(); else d.field("J", canonicalJson(v));
                }
                case "datetime", "timestamp" -> {
                    String pg = c.pgType == null ? "" : c.pgType;
                    if (pg.startsWith("timestamp with time zone")) {
                        OffsetDateTime v = rs.getObject(idx, OffsetDateTime.class);
                        if (v == null) d.nullField(); else d.field("T", v.toInstant().toString());
                    } else if (pg.startsWith("timestamp")) {
                        LocalDateTime v = rs.getObject(idx, LocalDateTime.class);
                        if (v == null) d.nullField(); else d.field("T", v.toInstant(ZoneOffset.UTC).toString());
                    } else if ("date".equals(pg)) {
                        LocalDate v = rs.getObject(idx, LocalDate.class);
                        if (v == null) d.nullField(); else d.field("A", v.toString());
                    } else {
                        throw new MigrationException("Unsupported source type " + pg + " for datetime column " + t.name + "." + c.name);
                    }
                }
                case "date" -> {
                    LocalDate v = rs.getObject(idx, LocalDate.class);
                    if (v == null) d.nullField(); else d.field("A", v.toString());
                }
                case "time" -> {
                    LocalTime v = rs.getObject(idx, LocalTime.class);
                    if (v == null) d.nullField(); else d.field("L", v.toString());
                }
                case "double", "float" -> {
                    double v = rs.getDouble(idx);
                    if (rs.wasNull()) d.nullField(); else d.field("F", Double.toString(v));
                }
                case "longblob", "mediumblob", "blob", "tinyblob", "varbinary", "binary" -> {
                    byte[] v = rs.getBytes(idx);
                    if (v == null) d.nullField(); else d.field("X", hex(v));
                }
                default -> throw new MigrationException("Unsupported target type for canonical digest: " + my + " (" + t.name + "." + c.name + ")");
            }
        }
        d.endRow();
    }

    public static void digestMysqlRow(RowDigest d, ResultSet rs, Schema.Table t) throws SQLException {
        for (int i = 0; i < t.columns.size(); i++) {
            Schema.Column c = t.columns.get(i);
            int idx = i + 1;
            String my = c.myType;
            switch (my) {
                case "bigint" -> {
                    long v = rs.getLong(idx);
                    if (rs.wasNull()) d.nullField(); else d.field("I", Long.toString(v));
                }
                case "int", "integer", "mediumint" -> {
                    int v = rs.getInt(idx);
                    if (rs.wasNull()) d.nullField(); else d.field("I", Integer.toString(v));
                }
                case "smallint" -> {
                    short v = rs.getShort(idx);
                    if (rs.wasNull()) d.nullField(); else d.field("I", Short.toString(v));
                }
                case "tinyint" -> {
                    if (c.sourceBoolean()) {
                        boolean v = rs.getBoolean(idx);
                        if (rs.wasNull()) d.nullField(); else d.field("B", v ? "1" : "0");
                    } else {
                        int v = rs.getInt(idx);
                        if (rs.wasNull()) d.nullField(); else d.field("I", Integer.toString(v));
                    }
                }
                case "boolean" -> {
                    boolean v = rs.getBoolean(idx);
                    if (rs.wasNull()) d.nullField(); else d.field("B", v ? "1" : "0");
                }
                case "decimal", "numeric" -> {
                    BigDecimal v = rs.getBigDecimal(idx);
                    if (v == null) d.nullField(); else d.field("D", canonicalDecimal(v));
                }
                case "varchar", "char", "text", "longtext", "mediumtext", "tinytext" -> {
                    String v = rs.getString(idx);
                    if (v == null) d.nullField(); else d.field("S", v);
                }
                case "json" -> {
                    String v = rs.getString(idx);
                    if (v == null) d.nullField(); else d.field("J", canonicalJson(v));
                }
                case "datetime", "timestamp" -> {
                    LocalDateTime v = rs.getObject(idx, LocalDateTime.class);
                    if (v == null) d.nullField(); else d.field("T", v.toInstant(ZoneOffset.UTC).toString());
                }
                case "date" -> {
                    LocalDate v = rs.getObject(idx, LocalDate.class);
                    if (v == null) d.nullField(); else d.field("A", v.toString());
                }
                case "time" -> {
                    LocalTime v = rs.getObject(idx, LocalTime.class);
                    if (v == null) d.nullField(); else d.field("L", v.toString());
                }
                case "double", "float" -> {
                    double v = rs.getDouble(idx);
                    if (rs.wasNull()) d.nullField(); else d.field("F", Double.toString(v));
                }
                case "longblob", "mediumblob", "blob", "tinyblob", "varbinary", "binary" -> {
                    byte[] v = rs.getBytes(idx);
                    if (v == null) d.nullField(); else d.field("X", hex(v));
                }
                default -> throw new MigrationException("Unsupported target type for canonical digest: " + my + " (" + t.name + "." + c.name + ")");
            }
        }
        d.endRow();
    }

    private static boolean isPgTextType(String pgType) {
        return "text".equals(pgType) || "character varying".equals(pgType) || "character".equals(pgType) || "citext".equals(pgType);
    }

    private static boolean isMyTextType(String myType) {
        return "varchar".equals(myType) || "char".equals(myType) || "text".equals(myType) || "longtext".equals(myType)
                || "mediumtext".equals(myType) || "tinytext".equals(myType);
    }

    /** Deterministic (binary) primary-key ordering on PostgreSQL: text keys must use byte-wise "C" collation. */
    public static String pgOrderBy(Schema.Table t) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < t.pk.size(); i++) {
            if (i > 0) sb.append(", ");
            Schema.Column c = t.column(t.pk.get(i));
            sb.append(Schema.qp(c.name));
            if (isPgTextType(c.pgType)) {
                sb.append(" COLLATE \"C\"");
            }
        }
        return sb.toString();
    }

    /** Deterministic (byte-wise) primary-key ordering on MySQL. */
    public static String mysqlOrderBy(Schema.Table t) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < t.pk.size(); i++) {
            if (i > 0) sb.append(", ");
            Schema.Column c = t.column(t.pk.get(i));
            if (isMyTextType(c.myType)) {
                sb.append("CAST(").append(Schema.q(c.name)).append(" AS BINARY)");
            } else {
                sb.append(Schema.q(c.name));
            }
        }
        return sb.toString();
    }
}
