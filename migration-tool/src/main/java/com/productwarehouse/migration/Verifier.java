package com.productwarehouse.migration;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** Post-copy verification: row counts, canonical checksums, auto-increment, foreign keys, Flyway history. */
public final class Verifier {
    private Verifier() {
    }

    public static final class Result {
        public boolean passed;
        public boolean rowCountsEqual = true;
        public boolean checksumsEqual = true;
        public boolean autoIncrementEqual = true;
        public boolean foreignKeysPassed = true;
        public boolean flywayPassed = true;
        public boolean targetOnlyTablesEmpty = true;
        public boolean autoIncrementChecked;
        public long totalRows;
        public int foreignKeysChecked;
        public int foreignKeyConstraintsActual;
        public long orphanRows;
        public int uniqueIndexes;
        public final List<String> flywayVersions = new ArrayList<>();
        public final List<String> failures = new ArrayList<>();
        public final List<TargetOnlyTableResult> targetOnlyTables = new ArrayList<>();
    }

    public static final class TargetOnlyTableResult {
        public String name;
        public long rows;
        public boolean empty;
    }

    public static Result verify(Connection mysql, String schema, List<Schema.Table> tables, List<Schema.ForeignKey> fks,
                                boolean checkAutoIncrement, List<String> expectedFlywayVersions,
                                List<String> targetOnlyTables) throws SQLException {
        Result r = new Result();
        r.autoIncrementChecked = checkAutoIncrement;

        for (Schema.Table t : tables) {
            // Row count
            try (Statement st = mysql.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + Schema.q(schema) + "." + Schema.q(t.name))) {
                rs.next();
                t.targetRows = rs.getLong(1);
            }
            t.rowsEqual = t.targetRows == t.sourceRows;
            if (!t.rowsEqual) {
                r.rowCountsEqual = false;
                r.failures.add("Row count mismatch for " + t.name + ": source=" + t.sourceRows + ", target=" + t.targetRows);
            }
            r.totalRows += t.targetRows;

            // Canonical row checksum, rows read in deterministic binary primary-key order on both sides.
            StringBuilder select = new StringBuilder("SELECT ");
            for (int i = 0; i < t.columns.size(); i++) {
                if (i > 0) select.append(", ");
                select.append(Schema.q(t.columns.get(i).name));
            }
            select.append(" FROM ").append(Schema.q(schema)).append(".").append(Schema.q(t.name))
                    .append(" ORDER BY ").append(Canonical.mysqlOrderBy(t));
            Canonical.RowDigest rd = new Canonical.RowDigest();
            try (Statement st = mysql.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
                st.setFetchSize(1000);
                try (ResultSet rs = st.executeQuery(select.toString())) {
                    while (rs.next()) {
                        Canonical.digestMysqlRow(rd, rs, t);
                    }
                }
            }
            t.targetDigest = rd.finish();
            t.digestEqual = t.targetDigest.equalsIgnoreCase(t.sourceDigest);
            if (!t.digestEqual) {
                r.checksumsEqual = false;
                r.failures.add("Content checksum mismatch for " + t.name + ": source=" + t.sourceDigest + ", target=" + t.targetDigest
                        + " (pk range in source backup: " + t.pkFirst + " .. " + t.pkLast + ")");
            }

            // AUTO_INCREMENT next value
            if (t.autoIncColumn != null) {
                long actual = Schema.mysqlAutoIncrement(mysql, schema, t.name);
                t.targetAutoInc = actual;
                if (checkAutoIncrement) {
                    t.autoIncEqual = actual == t.expectedNextAutoInc;
                    if (!t.autoIncEqual) {
                        r.autoIncrementEqual = false;
                        r.failures.add("AUTO_INCREMENT mismatch for " + t.name + "." + t.autoIncColumn + ": expected=" + t.expectedNextAutoInc + ", actual=" + actual);
                    }
                } else {
                    t.autoIncEqual = true;
                }
            } else {
                t.autoIncEqual = true;
            }

            t.uniqueIndexes = Schema.mysqlUniqueIndexCount(mysql, schema, t.name);
            r.uniqueIndexes += t.uniqueIndexes;
        }

        // New official tables that have no old PostgreSQL counterpart must stay empty. They are not part of
        // row-count/checksum totals (which cover source business tables only), but non-empty extra tables are rejected.
        for (String name : targetOnlyTables) {
            TargetOnlyTableResult tr = new TargetOnlyTableResult();
            tr.name = name;
            tr.rows = Schema.mysqlRowCount(mysql, schema, name);
            tr.empty = tr.rows == 0;
            r.targetOnlyTables.add(tr);
            if (!tr.empty) {
                r.targetOnlyTablesEmpty = false;
                r.failures.add("Target-only official table " + name + " is not empty in " + schema + ": rows=" + tr.rows + " (it must stay empty)");
            }
        }

        // Foreign keys: every target FK must be present and no child row may reference a missing parent.
        int actualFkCount = Schema.mysqlForeignKeyCount(mysql, schema);
        r.foreignKeyConstraintsActual = actualFkCount;
        r.foreignKeysChecked = fks.size();
        if (actualFkCount != fks.size()) {
            r.foreignKeysPassed = false;
            r.failures.add("Foreign key constraint count mismatch in " + schema + ": expected=" + fks.size() + ", actual=" + actualFkCount);
        }
        for (Schema.ForeignKey fk : fks) {
            StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM ")
                    .append(Schema.q(schema)).append(".").append(Schema.q(fk.child)).append(" c WHERE ");
            for (int i = 0; i < fk.childCols.size(); i++) {
                if (i > 0) sql.append(" AND ");
                sql.append("c.").append(Schema.q(fk.childCols.get(i))).append(" IS NOT NULL");
            }
            sql.append(" AND NOT EXISTS (SELECT 1 FROM ").append(Schema.q(schema)).append(".").append(Schema.q(fk.parent)).append(" p WHERE ");
            for (int i = 0; i < fk.childCols.size(); i++) {
                if (i > 0) sql.append(" AND ");
                sql.append("c.").append(Schema.q(fk.childCols.get(i))).append(" = p.").append(Schema.q(fk.parentCols.get(i)));
            }
            sql.append(")");
            long orphans;
            try (Statement st = mysql.createStatement(); ResultSet rs = st.executeQuery(sql.toString())) {
                rs.next();
                orphans = rs.getLong(1);
            }
            if (orphans > 0) {
                r.foreignKeysPassed = false;
                r.orphanRows += orphans;
                r.failures.add("Foreign key " + fk.name + " on " + fk.child + " has " + orphans + " orphan row(s) not present in " + fk.parent);
            }
        }

        // Flyway history
        r.flywayVersions.addAll(Schema.mysqlFlywayVersions(mysql, schema));
        r.flywayPassed = !r.flywayVersions.isEmpty() && r.flywayVersions.equals(expectedFlywayVersions);
        if (!r.flywayPassed) {
            r.failures.add("Flyway history mismatch in " + schema + ": expected=" + expectedFlywayVersions + ", actual=" + r.flywayVersions);
        }

        r.passed = r.rowCountsEqual && r.checksumsEqual && r.autoIncrementEqual && r.foreignKeysPassed && r.flywayPassed
                && r.targetOnlyTablesEmpty;
        return r;
    }
}
