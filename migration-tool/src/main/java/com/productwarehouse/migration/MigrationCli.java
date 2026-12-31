package com.productwarehouse.migration;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** Entry point of the standalone migration jar. */
public final class MigrationCli {
    private MigrationCli() {
    }

    public static void main(String[] args) {
        Options options;
        try {
            options = Options.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println("[ERROR] " + e.getMessage());
            System.err.println();
            System.err.println(Options.usage());
            System.exit(2);
            return;
        }
        if (options.help) {
            System.out.println(Options.usage());
            return;
        }

        Endpoints.PgSource source;
        Endpoints.MyTarget target;
        try {
            source = Endpoints.resolveSource(options);
            target = Endpoints.resolveTarget(options);
        } catch (Exception e) {
            System.err.println("[ERROR] " + describe(e));
            System.exit(2);
            return;
        }

        String stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC).format(Instant.now());
        Path backupDir = options.backupDir != null ? options.backupDir : Path.of("logs", "migration-backups", stamp);
        Path reportPath = options.report != null ? options.report : backupDir.resolve("migration-report.json");

        System.out.println("[INFO] PostgreSQL source " + source.display());
        System.out.println("[INFO] MySQL target " + target.display());
        System.out.println("[INFO] backup directory " + backupDir.toAbsolutePath());
        System.out.println("[INFO] report " + reportPath.toAbsolutePath());

        Report report = new Report();
        report.source = source;
        report.target = target;
        report.backupDirectory = backupDir;

        int exitCode = 0;
        try {
            new MigrationRunner(options, source, target, report, backupDir).run();
        } catch (Throwable e) {
            exitCode = 1;
            report.status = "FAILED";
            report.error = describe(e);
            System.out.println("[ERROR] " + report.error);
            if (options.debug) {
                e.printStackTrace(System.err);
            }
        } finally {
            try {
                report.write(reportPath);
                System.out.print(report.summary(reportPath));
            } catch (IOException ioe) {
                System.err.println("[WARN] could not write report " + reportPath.toAbsolutePath() + ": " + ioe.getMessage());
            }
        }
        System.exit(exitCode);
    }

    static String describe(Throwable e) {
        StringBuilder sb = new StringBuilder();
        Throwable cur = e;
        int depth = 0;
        while (cur != null && depth < 5) {
            String m = cur.getMessage();
            if (m == null || m.isBlank()) {
                m = cur.getClass().getSimpleName();
            } else {
                m = m.strip();
            }
            if (sb.indexOf(m) < 0) {
                if (sb.length() > 0) {
                    sb.append(" | caused by: ");
                }
                sb.append(m);
            }
            cur = cur.getCause();
            depth++;
        }
        return sb.toString();
    }
}
