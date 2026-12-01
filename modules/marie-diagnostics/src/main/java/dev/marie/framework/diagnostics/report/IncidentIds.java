package dev.marie.framework.diagnostics.report;

import dev.marie.framework.api.ApiStatus;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.regex.Pattern;

@ApiStatus.Internal
public final class IncidentIds {

    public static final String FILE_PREFIX = "incident-";
    public static final String FILE_SUFFIX = ".json";

    private static final DateTimeFormatter FILE_TIME =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault());

    private static final String REPORT_NAME = "incident-\\d{8}-\\d{6}-[0-9a-f]{12}\\.json";
    private static final Pattern REPORT_FILE = Pattern.compile(REPORT_NAME);
    private static final Pattern TEMP_FILE = Pattern.compile(REPORT_NAME + "\\d+\\.tmp");

    private IncidentIds() {}

    /** True only for names this framework generates, so other files in the folder are left alone. */
    public static boolean isReportFile(String name) {
        return REPORT_FILE.matcher(name).matches();
    }

    public static boolean isTempFile(String name) {
        return TEMP_FILE.matcher(name).matches();
    }

    public static String newId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    public static String fileName(Instant timestamp, String id) {
        return FILE_PREFIX + FILE_TIME.format(timestamp) + "-" + id + FILE_SUFFIX;
    }
}
