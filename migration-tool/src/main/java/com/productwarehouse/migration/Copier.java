package com.productwarehouse.migration;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/** Copies all rows from the PostgreSQL snapshot into the freshly migrated staging schema. */
public final class Copier {
    private Copier() {
    }

    public static long copy(Connection pg, Connection mysql, List<Schema.Table> tables, int batchSize) throws SQLException {
        long total = 0;
        try (Statement st = mysql.createStatement()) {
            st.execute("SET FOREIGN_KEY_CHECKS=0");
            // Flyway migrations V2/V4 seed reference permissions and role-permission rows into the fresh MySQL schema.
            // The old PostgreSQL database is the authoritative complete snapshot, so the staging tables are emptied
            // before the copy; otherwise those seed rows collide with the identical source rows. This only ever runs on
            // the private staging schema, never on an existing target database.
            for (Schema.Table t : tables) {
                st.execute("TRUNCATE TABLE " + Schema.q(t.name));
            }
            System.out.println("[COPY] cleared Flyway-seeded rows from " + tables.size() + " staging tables");
            st.execute("SET SESSION time_zone='+00:00'");
            st.execute("SET SESSION sql_mode='STRICT_ALL_TABLES,NO_ENGINE_SUBSTITUTION'");
        }
        try {
            for (Schema.Table t : tables) {
                long rows = copyTable(pg, mysql, t, batchSize);
                total += rows;
                System.out.println("[COPY] " + t.name + " rows=" + rows);
            }
        } finally {
            try (Statement st = mysql.createStatement()) {
                st.execute("SET FOREIGN_KEY_CHECKS=1");
            } catch (SQLException ignored) {
                // The connection is about to be closed; rollback discards the staging transaction.
            }
        }
        return total;
    }

    private static long copyTable(Connection pg, Connection mysql, Schema.Table t, int batchSize) throws SQLException {
        StringBuilder select = new StringBuilder("SELECT ");
        StringBuilder insert = new StringBuilder("INSERT INTO ").append(Schema.q(t.name)).append(" (");
        StringBuilder marks = new StringBuilder();
        for (int i = 0; i < t.columns.size(); i++) {
            Schema.Column c = t.columns.get(i);
            if (i > 0) {
                select.append(", ");
                insert.append(", ");
                marks.append(", ");
            }
            select.append(Schema.qp(c.name));
            insert.append(Schema.q(c.name));
            marks.append('?');
        }
        select.append(" FROM \"public\".").append(Schema.qp(t.name));
        insert.append(") VALUES (").append(marks).append(")");
        String insertSql = insert.toString();
        long count = 0;
        String currentPk = null;

        try (Statement st = pg.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
            st.setFetchSize(1000);
            try (ResultSet rs = st.executeQuery(select.toString());
                 PreparedStatement ps = mysql.prepareStatement(insertSql)) {
                int inBatch = 0;
            while (rs.next()) {
                currentPk = pkString(rs, t);
                try {
                    for (int i = 0; i < t.columns.size(); i++) {
                        bind(ps, rs, i + 1, t.columns.get(i));
                    }
                    ps.addBatch();
                    inBatch++;
                    count++;
                    if (inBatch >= batchSize) {
                        ps.executeBatch();
                        ps.clearBatch();
                        inBatch = 0;
                    }
                } catch (SQLException e) {
                    throw new MigrationException("Copy failed for table " + t.name + " at primary key " + currentPk + " (" + (count) + " rows processed): " + sqlMessage(e), e);
                }
            }
                if (inBatch > 0) {
                    try {
                        ps.executeBatch();
                        ps.clearBatch();
                    } catch (SQLException e) {
                        throw new MigrationException("Copy failed for table " + t.name + " near primary key " + currentPk + " (" + count + " rows processed): " + sqlMessage(e), e);
                    }
                }
            }
        }
        return count;
    }

    private static void bind(PreparedStatement ps, ResultSet rs, int idx, Schema.Column c) throws SQLException {
        String my = c.myType;
        String pg = c.pgType == null ? "" : c.pgType;
        switch (my) {
            case "bigint" -> {
                long v = rs.getLong(c.name);
                if (rs.wasNull()) ps.setNull(idx, Types.BIGINT); else ps.setLong(idx, v);
            }
            case "int", "integer", "mediumint" -> {
                int v = rs.getInt(c.name);
                if (rs.wasNull()) ps.setNull(idx, Types.INTEGER); else ps.setInt(idx, v);
            }
            case "smallint" -> {
                short v = rs.getShort(c.name);
                if (rs.wasNull()) ps.setNull(idx, Types.SMALLINT); else ps.setShort(idx, v);
            }
            case "tinyint" -> {
                if (c.sourceBoolean()) {
                    boolean v = rs.getBoolean(c.name);
                    if (rs.wasNull()) ps.setNull(idx, Types.TINYINT); else ps.setBoolean(idx, v);
                } else {
                    int v = rs.getInt(c.name);
                    if (rs.wasNull()) ps.setNull(idx, Types.TINYINT); else ps.setInt(idx, v);
                }
            }
            case "boolean" -> {
                boolean v = rs.getBoolean(c.name);
                if (rs.wasNull()) ps.setNull(idx, Types.BOOLEAN); else ps.setBoolean(idx, v);
            }
            case "decimal", "numeric" -> {
                BigDecimal v = rs.getBigDecimal(c.name);
                if (v == null) ps.setNull(idx, Types.DECIMAL); else ps.setBigDecimal(idx, v);
            }
            case "varchar", "char", "text", "longtext", "mediumtext", "tinytext", "json" -> {
                String v = rs.getString(c.name);
                if (v == null) ps.setNull(idx, Types.VARCHAR); else ps.setString(idx, v);
            }
            case "datetime", "timestamp" -> {
                if (pg.startsWith("timestamp with time zone")) {
                    OffsetDateTime v = rs.getObject(c.name, OffsetDateTime.class);
                    if (v == null) {
                        ps.setNull(idx, Types.TIMESTAMP);
                    } else {
                        // MySQL DATETIME(6) holds UTC wall-clock (Hibernate jdbc.time_zone=UTC, entities use Instant).
                        LocalDateTime utc = v.toInstant().atOffset(ZoneOffset.UTC).toLocalDateTime();
                        ps.setObject(idx, utc);
                    }
                } else if (pg.startsWith("timestamp")) {
                    LocalDateTime v = rs.getObject(c.name, LocalDateTime.class);
                    if (v == null) ps.setNull(idx, Types.TIMESTAMP); else ps.setObject(idx, v);
                } else if ("date".equals(pg)) {
                    LocalDate v = rs.getObject(c.name, LocalDate.class);
                    if (v == null) ps.setNull(idx, Types.TIMESTAMP); else ps.setObject(idx, v.atStartOfDay());
                } else {
                    throw new MigrationException("Unsupported source type for datetime column " + c.name + ": " + pg);
                }
            }
            case "date" -> {
                LocalDate v = rs.getObject(c.name, LocalDate.class);
                if (v == null) ps.setNull(idx, Types.DATE); else ps.setObject(idx, v);
            }
            case "time" -> {
                LocalTime v = rs.getObject(c.name, LocalTime.class);
                if (v == null) ps.setNull(idx, Types.TIME); else ps.setObject(idx, v);
            }
            case "double", "float" -> {
                double v = rs.getDouble(c.name);
                if (rs.wasNull()) ps.setNull(idx, Types.DOUBLE); else ps.setDouble(idx, v);
            }
            case "longblob", "mediumblob", "blob", "tinyblob", "varbinary", "binary" -> {
                byte[] v = rs.getBytes(c.name);
                if (v == null) ps.setNull(idx, Types.BINARY); else ps.setBytes(idx, v);
            }
            default -> throw new MigrationException("Unsupported target type for copy: " + my + " (" + c.name + ")");
        }
    }

    private static String pkString(ResultSet rs, Schema.Table t) {
        try {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < t.pk.size(); i++) {
                if (i > 0) sb.append("|");
                sb.append(rs.getString(t.pk.get(i)));
            }
            String s = sb.toString();
            return s.length() > 200 ? s.substring(0, 200) + "..." : s;
        } catch (SQLException e) {
            return "?";
        }
    }

    static String sqlMessage(SQLException e) {
        StringBuilder sb = new StringBuilder();
        SQLException cur = e;
        int depth = 0;
        while (cur != null && depth < 4) {
            if (sb.length() > 0) sb.append(" | ");
            sb.append(cur.getMessage());
            cur = cur.getNextException();
            depth++;
        }
        return sb.toString();
    }
}
