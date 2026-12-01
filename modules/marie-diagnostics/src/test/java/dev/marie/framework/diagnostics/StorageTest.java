package dev.marie.framework.diagnostics;

import com.google.gson.JsonObject;
import dev.marie.framework.diagnostics.report.IncidentIds;
import dev.marie.framework.diagnostics.report.ReportRetention;
import dev.marie.framework.diagnostics.report.ReportStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class StorageTest {

    @TempDir
    Path root;

    @Test
    void writesPerModFolderAtomically() throws IOException {
        ReportStore store = new ReportStore(root);
        JsonObject report = new JsonObject();
        report.addProperty("schemaVersion", 1);
        String name = IncidentIds.fileName(Instant.now(), "abc123");
        assertNull(store.write("nourished", name, report, 20));

        Path file = root.resolve("nourished").resolve("crash-reports").resolve(name);
        assertTrue(Files.isRegularFile(file));
        assertTrue(Files.readString(file).contains("\"schemaVersion\": 1"));
        try (Stream<Path> files = Files.list(file.getParent())) {
            assertEquals(1, files.count(), "no temporary file left behind");
        }
        assertEquals("nourished/crash-reports/" + name, store.displayPath("nourished", name));
    }

    @Test
    void rejectsUnsafeModIdsAndFileNames() {
        ReportStore store = new ReportStore(root);
        assertThrows(IllegalArgumentException.class, () -> store.folder("../etc"));
        assertThrows(IllegalArgumentException.class, () -> store.write("ok", "../x.json", new JsonObject(), 5));
    }

    @Test
    void writeFailureIsReportedNotHidden() throws IOException {
        Path blocker = root.resolve("mymod");
        Files.writeString(blocker, "a file where the folder should be");
        ReportStore store = new ReportStore(root);
        assertThrows(IOException.class, () -> store.write("mymod",
                IncidentIds.fileName(Instant.now(), "id"), new JsonObject(), 5));
    }

    @Test
    void retentionKeepsNewestReportsOnly() throws IOException {
        Path dir = Files.createDirectories(root.resolve("m"));
        for (int i = 1; i <= 25; i++) {
            Files.writeString(dir.resolve(String.format("incident-20261124-1200%02d-x.json", i)), "{ broken");
        }
        Files.writeString(dir.resolve("notes.txt"), "user file");
        Path staleTmp = Files.writeString(dir.resolve("incident-old.json123.tmp"), "partial");
        Files.setLastModifiedTime(staleTmp, FileTime.fromMillis(System.currentTimeMillis() - 120_000));
        Path freshTmp = Files.writeString(dir.resolve("incident-new.json456.tmp"), "in progress");

        assertEquals(5, ReportRetention.prune(dir, 20));
        try (Stream<Path> files = Files.list(dir)) {
            List<String> names = files.map(p -> p.getFileName().toString()).sorted().toList();
            assertTrue(names.contains("notes.txt"));
            assertTrue(names.contains("incident-20261124-120025-x.json"));
            assertFalse(names.contains("incident-20261124-120005-x.json"));
            assertTrue(names.contains("incident-20261124-120006-x.json"));
            assertFalse(names.contains(staleTmp.getFileName().toString()));
            assertTrue(names.contains(freshTmp.getFileName().toString()));
        }
    }

    @Test
    void retentionBreaksSameSecondTiesByWriteOrder() throws IOException {
        Path dir = Files.createDirectories(root.resolve("ties"));
        Path older = Files.writeString(dir.resolve("incident-20261124-120000-zzz.json"), "{}");
        Path newer = Files.writeString(dir.resolve("incident-20261124-120000-aaa.json"), "{}");
        long now = System.currentTimeMillis();
        Files.setLastModifiedTime(older, FileTime.fromMillis(now - 500));
        Files.setLastModifiedTime(newer, FileTime.fromMillis(now));

        assertEquals(1, ReportRetention.prune(dir, 1));
        assertTrue(Files.exists(newer));
        assertFalse(Files.exists(older));
    }

    @Test
    void reportJustWrittenSurvivesEvenWhenItLooksOldest() throws IOException {
        ReportStore store = new ReportStore(root);
        Path dir = Files.createDirectories(store.folder("rollback"));
        long future = System.currentTimeMillis() + 3_600_000;
        for (int i = 0; i < 3; i++) {
            Path p = Files.writeString(dir.resolve("incident-20261124-13000" + i + "-old.json"), "{}");
            Files.setLastModifiedTime(p, FileTime.fromMillis(future + i));
        }
        String name = "incident-20261124-120000-new.json";
        assertNull(store.write("rollback", name, new JsonObject(), 3));

        assertTrue(Files.exists(dir.resolve(name)), "the report Minecraft's crash file points at is kept");
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals(3, files.count());
        }
    }

    @Test
    void textCutInsideAnEmojiStillWrites() throws IOException {
        ReportStore store = new ReportStore(root);
        JsonObject report = new JsonObject();
        report.addProperty("cut", "half \uD83D");
        report.addProperty("whole", "ok \uD83D\uDE00");
        String name = IncidentIds.fileName(Instant.now(), "emoji1");
        assertNull(store.write("nourished", name, report, 20));

        String text = Files.readString(root.resolve("nourished").resolve("crash-reports").resolve(name));
        assertTrue(text.contains("half \uFFFD"));
        assertTrue(text.contains("ok \uD83D\uDE00"));
    }

    @Test
    void fileNamesSortByTime() {
        String earlier = IncidentIds.fileName(Instant.parse("2026-01-01T00:00:00Z"), "zzz");
        String later = IncidentIds.fileName(Instant.parse("2026-01-01T00:00:01Z"), "aaa");
        assertTrue(earlier.compareTo(later) < 0);
    }
}
