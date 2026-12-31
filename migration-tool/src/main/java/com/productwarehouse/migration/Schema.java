package com.productwarehouse.migration;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Schema metadata and PostgreSQL -> MySQL compatibility checks. */
public final class Schema {
    public static final String FLYWAY_TABLE = "flyway_schema_history";
    private static final String IDENT = "[a-z_][a-z0-9_]*";

    private Schema() {
    }

    public static final class Column {
        public String name;
        public String pgType = "";
        public String myType = "";
        public String myColumnType = "";
        public boolean pgNullable;
        public boolean myNullable;
        public String myDefault;
        public boolean myHasDefault;
        public boolean myGenerated;
        public int ordinal;
        public Long charMaxLen;
        public Integer numPrecision;
        public Integer numScale;

        public boolean sourceBoolean() {
            return "boolean".equals(pgType);
        }
    }

    public static final class Table {
        public String name;
        public final List<Column> columns = new ArrayList<>();
        public final List<String> pk = new ArrayList<>();
        public String autoIncColumn;
        public long expectedNextAutoInc = -1;
        // source snapshot / backup facts
        public long sourceRows = -1;
        public String sourceDigest;
        public String pkFirst;
        public String pkLast;
        public String backupFile;
        public long backupBytes;
        public String backupFileSha256;
        // target verification facts
        public long targetRows = -1;
        public String targetDigest;
        public Long targetAutoInc;
        public boolean autoIncEqual;
        public boolean rowsEqual;
        public boolean digestEqual;
        public int uniqueIndexes;

        public Column column(String name) {
            for (Column c : columns) {
                if (c.name.equalsIgnoreCase(name)) {
                    return c;
                }
            }
            return null;
        }
    }

    public static final class ForeignKey {
        public String name;
        public String child;
        public String parent;
        public final List<String> childCols = new ArrayList<>();
        public final List<String> parentCols = new ArrayList<>();
    }

    /** A newly introduced official MySQL column that has no counterpart in the old PostgreSQL source. */
    public static final class TargetOnlyColumn {
        public String table;
        public String column;
        public String mysqlType;
        public boolean nullable;
        public boolean hasDefault;
        public boolean generated;
        public String defaultValue;
    }

    /** Differences that are safe for an old snapshot: extra official tables (must be empty) and defaulted columns. */
    public static final class SchemaDiff {
        public final List<String> targetOnlyTables = new ArrayList<>();
        public final List<TargetOnlyColumn> targetOnlyColumns = new ArrayList<>();
    }

    public static void requireIdentifier(String value, String what) {
        if (value == null || !value.matches(IDENT)) {
            throw new MigrationException("Unsafe or unexpected " + what + " identifier: " + value);
        }
    }

    public static String q(String identifier) {
        return "`" + identifier.replace("`", "``") + "`";
    }

    public static String qp(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    public static boolean schemaExists(Connection mysql, String schema) throws SQLException {
        try (PreparedStatement ps = mysql.prepareStatement("SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME=?")) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1) > 0;
            }
        }
    }

    public static String mysqlServerVersion(Connection mysql) throws SQLException {
        try (Statement s = mysql.createStatement(); ResultSet rs = s.executeQuery("SELECT VERSION()")) {
            rs.next();
            return rs.getString(1);
        }
    }

    public static String databaseCollation(Connection mysql, String schema) throws SQLException {
        try (PreparedStatement ps = mysql.prepareStatement("SELECT DEFAULT_COLLATION_NAME FROM information_schema.SCHEMATA WHERE SCHEMA_NAME=?")) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    public static List<String> mysqlBaseTables(Connection mysql, String schema) throws SQLException {
        List<String> names = new ArrayList<>();
        try (PreparedStatement ps = mysql.prepareStatement(
                "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA=? AND TABLE_TYPE='BASE TABLE' ORDER BY TABLE_NAME")) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    names.add(rs.getString(1));
                }
            }
        }
        return names;
    }

    public static List<Table> readMysqlBusinessSchema(Connection mysql, String schema) throws SQLException {
        List<Table> tables = new ArrayList<>();
        for (String tableName : mysqlBaseTables(mysql, schema)) {
            if (FLYWAY_TABLE.equals(tableName)) {
                continue;
            }
            requireIdentifier(tableName, "table");
            Table t = new Table();
            t.name = tableName;
            String sql = "SELECT COLUMN_NAME, DATA_TYPE, IS_NULLABLE, COLUMN_TYPE, EXTRA, COLUMN_DEFAULT, CHARACTER_MAXIMUM_LENGTH, NUMERIC_PRECISION, NUMERIC_SCALE, ORDINAL_POSITION "
                    + "FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=? AND TABLE_NAME=? ORDER BY ORDINAL_POSITION";
            try (PreparedStatement ps = mysql.prepareStatement(sql)) {
                ps.setString(1, schema);
                ps.setString(2, tableName);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Column c = new Column();
                        c.name = rs.getString("COLUMN_NAME");
                        requireIdentifier(c.name, "column");
                        c.myType = rs.getString("DATA_TYPE").toLowerCase(Locale.ROOT);
                        c.myColumnType = rs.getString("COLUMN_TYPE");
                        c.myNullable = "YES".equalsIgnoreCase(rs.getString("IS_NULLABLE"));
                        c.ordinal = rs.getInt("ORDINAL_POSITION");
                        long charLen = rs.getLong("CHARACTER_MAXIMUM_LENGTH");
                        if (!rs.wasNull()) {
                            c.charMaxLen = charLen;
                        }
                        int prec = rs.getInt("NUMERIC_PRECISION");
                        if (!rs.wasNull()) {
                            c.numPrecision = prec;
                        }
                        int scale = rs.getInt("NUMERIC_SCALE");
                        if (!rs.wasNull()) {
                            c.numScale = scale;
                        }
                        String defaultValue = rs.getString("COLUMN_DEFAULT");
                        if (defaultValue != null) {
                            c.myDefault = defaultValue;
                            c.myHasDefault = true;
                        }
                        String extra = rs.getString("EXTRA");
                        if (extra != null) {
                            String lowerExtra = extra.toLowerCase(Locale.ROOT);
                            if (lowerExtra.contains("auto_increment")) {
                                if (t.autoIncColumn != null) {
                                    throw new MigrationException("Table " + tableName + " has more than one AUTO_INCREMENT column");
                                }
                                t.autoIncColumn = c.name;
                            }
                            if (lowerExtra.contains("virtual generated") || lowerExtra.contains("stored generated")) {
                                c.myGenerated = true;
                            }
                        }
                        t.columns.add(c);
                    }
                }
            }
            if (t.columns.isEmpty()) {
                throw new MigrationException("Target table " + tableName + " has no columns");
            }
            t.pk.addAll(mysqlPrimaryKey(mysql, schema, tableName));
            if (t.pk.isEmpty()) {
                throw new MigrationException("Target table " + tableName + " has no primary key; canonical ordering/checksums require one");
            }
            for (String pk : t.pk) {
                requireIdentifier(pk, "primary key column");
                if (t.column(pk) == null) {
                    throw new MigrationException("Primary key column " + pk + " not found in target table " + tableName);
                }
            }
            tables.add(t);
        }
        return tables;
    }

    public static List<String> mysqlPrimaryKey(Connection mysql, String schema, String table) throws SQLException {
        List<String> pk = new ArrayList<>();
        String sql = "SELECT k.COLUMN_NAME FROM information_schema.TABLE_CONSTRAINTS t "
                + "JOIN information_schema.KEY_COLUMN_USAGE k "
                + "ON t.CONSTRAINT_SCHEMA=k.CONSTRAINT_SCHEMA AND t.TABLE_NAME=k.TABLE_NAME AND t.CONSTRAINT_NAME=k.CONSTRAINT_NAME "
                + "WHERE t.CONSTRAINT_TYPE='PRIMARY KEY' AND t.TABLE_SCHEMA=? AND t.TABLE_NAME=? ORDER BY k.ORDINAL_POSITION";
        try (PreparedStatement ps = mysql.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, table);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    pk.add(rs.getString(1));
                }
            }
        }
        return pk;
    }

    public static List<ForeignKey> mysqlForeignKeys(Connection mysql, String schema) throws SQLException {
        Map<String, ForeignKey> byKey = new LinkedHashMap<>();
        String sql = "SELECT CONSTRAINT_NAME, TABLE_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME, REFERENCED_COLUMN_NAME "
                + "FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA=? AND REFERENCED_TABLE_NAME IS NOT NULL "
                + "ORDER BY TABLE_NAME, CONSTRAINT_NAME, ORDINAL_POSITION";
        try (PreparedStatement ps = mysql.prepareStatement(sql)) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String key = rs.getString("TABLE_NAME") + "|" + rs.getString("CONSTRAINT_NAME");
                    ForeignKey fk = byKey.computeIfAbsent(key, k -> new ForeignKey());
                    fk.name = rs.getString("CONSTRAINT_NAME");
                    fk.child = rs.getString("TABLE_NAME");
                    fk.parent = rs.getString("REFERENCED_TABLE_NAME");
                    fk.childCols.add(rs.getString("COLUMN_NAME"));
                    fk.parentCols.add(rs.getString("REFERENCED_COLUMN_NAME"));
                }
            }
        }
        List<ForeignKey> result = new ArrayList<>(byKey.values());
        for (ForeignKey fk : result) {
            requireIdentifier(fk.child, "foreign key child table");
            requireIdentifier(fk.parent, "foreign key parent table");
            for (String c : fk.childCols) requireIdentifier(c, "foreign key child column");
            for (String c : fk.parentCols) requireIdentifier(c, "foreign key parent column");
        }
        return result;
    }

    public static long mysqlAutoIncrement(Connection mysql, String schema, String table) throws SQLException {
        try (Statement s = mysql.createStatement()) {
            s.execute("SET SESSION information_schema_stats_expiry=0");
        }
        try (PreparedStatement ps = mysql.prepareStatement(
                "SELECT AUTO_INCREMENT FROM information_schema.TABLES WHERE TABLE_SCHEMA=? AND TABLE_NAME=?")) {
            ps.setString(1, schema);
            ps.setString(2, table);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    long v = rs.getLong(1);
                    if (!rs.wasNull()) {
                        return v;
                    }
                }
                return 1L;
            }
        }
    }

    public static long mysqlRowCount(Connection mysql, String schema, String table) throws SQLException {
        try (Statement s = mysql.createStatement();
             ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM " + q(schema) + "." + q(table))) {
            rs.next();
            return rs.getLong(1);
        }
    }

    public static int mysqlUniqueIndexCount(Connection mysql, String schema, String table) throws SQLException {
        try (PreparedStatement ps = mysql.prepareStatement(
                "SELECT COUNT(DISTINCT INDEX_NAME) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=? AND TABLE_NAME=? AND NON_UNIQUE=0")) {
            ps.setString(1, schema);
            ps.setString(2, table);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public static int mysqlForeignKeyCount(Connection mysql, String schema) throws SQLException {
        try (PreparedStatement ps = mysql.prepareStatement(
                "SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA=? AND CONSTRAINT_TYPE='FOREIGN KEY'")) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public static List<String> mysqlFlywayVersions(Connection mysql, String schema) throws SQLException {
        List<String> versions = new ArrayList<>();
        if (!schemaExists(mysql, schema)) {
            return versions;
        }
        boolean hasHistory = mysqlBaseTables(mysql, schema).contains(FLYWAY_TABLE);
        if (!hasHistory) {
            return versions;
        }
        try (Statement s = mysql.createStatement();
             ResultSet rs = s.executeQuery("SELECT version, success FROM " + q(schema) + "." + q(FLYWAY_TABLE) + " ORDER BY installed_rank")) {
            while (rs.next()) {
                String version = rs.getString(1);
                boolean success = rs.getBoolean(2);
                if (!success) {
                    throw new MigrationException("Flyway history in " + schema + " contains a failed migration (version " + version + ")");
                }
                versions.add(version);
            }
        }
        return versions;
    }

    // ------------------------------------------------------------------ PostgreSQL

    private static final class PgColumn {
        String name;
        String dataType;
        boolean nullable;
        Long charLen;
        Integer precision;
        Integer scale;
    }

    private static final class PgTable {
        String name;
        final Map<String, PgColumn> columns = new LinkedHashMap<>();
        final List<String> pk = new ArrayList<>();
    }

    private static Map<String, PgTable> readPgSchema(Connection pg) throws SQLException {
        Map<String, PgTable> tables = new LinkedHashMap<>();
        try (Statement s = pg.createStatement();
             ResultSet rs = s.executeQuery("SELECT table_name FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE' ORDER BY table_name")) {
            while (rs.next()) {
                String name = rs.getString(1);
                if (FLYWAY_TABLE.equals(name)) {
                    continue;
                }
                PgTable t = new PgTable();
                t.name = name;
                tables.put(name, t);
            }
        }
        String colSql = "SELECT column_name, data_type, is_nullable, character_maximum_length, numeric_precision, numeric_scale "
                + "FROM information_schema.columns WHERE table_schema='public' AND table_name=? ORDER BY ordinal_position";
        try (PreparedStatement ps = pg.prepareStatement(colSql)) {
            for (PgTable t : tables.values()) {
                ps.setString(1, t.name);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        PgColumn c = new PgColumn();
                        c.name = rs.getString(1);
                        c.dataType = rs.getString(2).toLowerCase(Locale.ROOT);
                        c.nullable = "YES".equalsIgnoreCase(rs.getString(3));
                        long cl = rs.getLong(4);
                        if (!rs.wasNull()) {
                            c.charLen = cl;
                        }
                        int p = rs.getInt(5);
                        if (!rs.wasNull()) {
                            c.precision = p;
                        }
                        int sc = rs.getInt(6);
                        if (!rs.wasNull()) {
                            c.scale = sc;
                        }
                        t.columns.put(c.name, c);
                    }
                }
            }
        }
        String pkSql = "SELECT kcu.column_name FROM information_schema.table_constraints tc "
                + "JOIN information_schema.key_column_usage kcu ON tc.constraint_schema=kcu.constraint_schema AND tc.constraint_name=kcu.constraint_name AND tc.table_name=kcu.table_name "
                + "WHERE tc.constraint_type='PRIMARY KEY' AND tc.table_schema='public' AND tc.table_name=? ORDER BY kcu.ordinal_position";
        try (PreparedStatement ps = pg.prepareStatement(pkSql)) {
            for (PgTable t : tables.values()) {
                ps.setString(1, t.name);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        t.pk.add(rs.getString(1));
                    }
                }
            }
        }
        return tables;
    }

    private static Set<String> allowedMysqlTypes(String pgType) {
        return switch (pgType) {
            case "bigint" -> Set.of("bigint");
            case "integer" -> Set.of("int", "integer", "bigint");
            case "smallint" -> Set.of("smallint", "int", "tinyint");
            case "character varying" -> Set.of("varchar");
            case "character" -> Set.of("char", "varchar");
            case "text" -> Set.of("longtext", "mediumtext", "text", "tinytext");
            case "jsonb", "json" -> Set.of("json");
            case "numeric", "decimal" -> Set.of("decimal");
            case "timestamp with time zone", "timestamp without time zone" -> Set.of("datetime", "timestamp");
            case "boolean" -> Set.of("tinyint", "bit");
            case "bytea" -> Set.of("longblob", "mediumblob", "blob", "tinyblob", "varbinary", "binary");
            case "date" -> Set.of("date");
            case "time without time zone", "time with time zone" -> Set.of("time");
            case "double precision" -> Set.of("double");
            case "real" -> Set.of("float", "double");
            case "uuid" -> Set.of("char", "varchar");
            default -> Set.of();
        };
    }

    public static SchemaDiff mergeAndValidatePg(Connection pg, List<Table> tables, List<String> warnings) throws SQLException {
        Map<String, PgTable> pgTables = readPgSchema(pg);
        Set<String> targetNames = new LinkedHashSet<>();
        for (Table t : tables) {
            targetNames.add(t.name);
        }
        Set<String> sourceNames = new LinkedHashSet<>(pgTables.keySet());
        Set<String> missingInTarget = new LinkedHashSet<>(sourceNames);
        missingInTarget.removeAll(targetNames);
        if (!missingInTarget.isEmpty()) {
            throw new MigrationException("Schema mismatch: source business tables missing from the target schema " + missingInTarget);
        }
        SchemaDiff diff = new SchemaDiff();
        List<Table> sourceBacked = new ArrayList<>();
        for (Table t : tables) {
            if (sourceNames.contains(t.name)) {
                sourceBacked.add(t);
            } else {
                // A newer official migration (e.g. V10) may create tables that did not exist in the old
                // PostgreSQL release. They are never copied or checksummed; the caller enforces that they stay empty.
                diff.targetOnlyTables.add(t.name);
            }
        }
        tables.clear();
        tables.addAll(sourceBacked);
        for (Table t : tables) {
            PgTable src = pgTables.get(t.name);
            Set<String> targetCols = new LinkedHashSet<>();
            List<Column> sharedColumns = new ArrayList<>();
            for (Column c : t.columns) {
                targetCols.add(c.name);
                PgColumn pc = src.columns.get(c.name);
                if (pc == null) {
                    if (!c.myNullable && !c.myHasDefault && !c.myGenerated) {
                        throw new MigrationException("Schema mismatch: target-only column " + t.name + "." + c.name + " (" + c.myColumnType
                                + ") is NOT NULL without a default or generation expression; old rows cannot be copied safely");
                    }
                    TargetOnlyColumn extra = new TargetOnlyColumn();
                    extra.table = t.name;
                    extra.column = c.name;
                    extra.mysqlType = c.myColumnType;
                    extra.nullable = c.myNullable;
                    extra.hasDefault = c.myHasDefault;
                    extra.generated = c.myGenerated;
                    extra.defaultValue = c.myDefault;
                    diff.targetOnlyColumns.add(extra);
                    // Omit this column from backup/copy/checksum so MySQL fills its default, NULL or generated value.
                    continue;
                }
                c.pgType = pc.dataType;
                c.pgNullable = pc.nullable;
                Set<String> allowed = allowedMysqlTypes(pc.dataType);
                if (!allowed.contains(c.myType)) {
                    throw new MigrationException("Unsupported type mapping for " + t.name + "." + c.name + ": PostgreSQL " + pc.dataType
                            + " -> MySQL " + c.myType + " (" + c.myColumnType + "); allowed MySQL types: " + allowed);
                }
                if (pc.nullable && !c.myNullable) {
                    warnings.add(t.name + "." + c.name + ": source column is nullable but the MySQL target is NOT NULL; NULL rows (if any) will fail the copy");
                }
                if (pc.charLen != null && c.charMaxLen != null && c.charMaxLen > 0 && pc.charLen > c.charMaxLen) {
                    warnings.add(t.name + "." + c.name + ": source max length " + pc.charLen + " exceeds MySQL target length " + c.charMaxLen + "; oversized rows fail the copy in strict mode");
                }
                // Only PostgreSQL numeric/decimal columns have a user-visible precision/scale. For bigint/integer the
                // information_schema precision (64/32 bits) is not a decimal digit count and must not trigger a warning.
                if (Set.of("numeric", "decimal").contains(pc.dataType)
                        && pc.precision != null && c.numPrecision != null && pc.scale != null && c.numScale != null) {
                    if (pc.scale > c.numScale || (pc.precision - pc.scale) > (c.numPrecision - c.numScale)) {
                        warnings.add(t.name + "." + c.name + ": source numeric(" + pc.precision + "," + pc.scale + ") is wider than MySQL numeric(" + c.numPrecision + "," + c.numScale + "); verification rejects any rounding or overflow");
                    }
                }
                sharedColumns.add(c);
            }
            Set<String> sourceCols = new LinkedHashSet<>(src.columns.keySet());
            sourceCols.removeAll(targetCols);
            if (!sourceCols.isEmpty()) {
                throw new MigrationException("Schema mismatch: source columns " + sourceCols + " in table " + t.name + " have no target column");
            }
            if (!src.pk.equals(t.pk)) {
                throw new MigrationException("Primary key mismatch for table " + t.name + ": source " + src.pk + ", target " + t.pk);
            }
            t.columns.clear();
            t.columns.addAll(sharedColumns);
            computeExpectedAutoIncrement(pg, t);
        }
        return diff;
    }

    private static void computeExpectedAutoIncrement(Connection pg, Table t) throws SQLException {
        if (t.autoIncColumn == null) {
            return;
        }
        Column c = t.column(t.autoIncColumn);
        if (c == null || !Set.of("bigint", "integer", "smallint").contains(c.pgType)) {
            throw new MigrationException("AUTO_INCREMENT column " + t.name + "." + t.autoIncColumn + " maps from unsupported PostgreSQL type " + (c == null ? "?" : c.pgType));
        }
        long maxId;
        try (Statement s = pg.createStatement();
             ResultSet rs = s.executeQuery("SELECT COALESCE(MAX(" + qp(c.name) + "), 0) FROM \"public\"." + qp(t.name))) {
            rs.next();
            maxId = rs.getLong(1);
        }
        if (maxId == Long.MAX_VALUE) {
            throw new MigrationException("AUTO_INCREMENT space exhausted for " + t.name + "." + t.autoIncColumn);
        }
        long maxNext = maxId + 1;
        String seq = null;
        try (PreparedStatement ps = pg.prepareStatement("SELECT pg_get_serial_sequence(?, ?)")) {
            ps.setString(1, "public." + t.name);
            ps.setString(2, c.name);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    seq = rs.getString(1);
                }
            }
        }
        long next = maxNext;
        if (seq != null) {
            int dot = seq.lastIndexOf('.');
            String schema = dot > 0 ? seq.substring(0, dot).replace("\"", "") : "public";
            String seqName = dot > 0 ? seq.substring(dot + 1).replace("\"", "") : seq.replace("\"", "");
            requireIdentifier(schema, "sequence schema");
            requireIdentifier(seqName, "sequence name");
            try (Statement s = pg.createStatement();
                 ResultSet rs = s.executeQuery("SELECT last_value, is_called FROM " + qp(schema) + "." + qp(seqName))) {
                rs.next();
                long last = rs.getLong(1);
                boolean called = rs.getBoolean(2);
                long seqNext = called ? (last == Long.MAX_VALUE ? Long.MAX_VALUE : last + 1) : last;
                next = Math.max(next, seqNext);
            }
        }
        t.expectedNextAutoInc = next;
    }
}
