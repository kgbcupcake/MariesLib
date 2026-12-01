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
        String name = IncidentIds.fileName(Instant.now(), "0123456789ab");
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
                IncidentIds.fileName(Instant.now(), "0123456789ab"), new JsonObject(), 5));
    }

    private static String name(int second, int id) {
        return String.format("incident-20261124-1200%02d-%012x.json", second, id);
    }

    private static Path old(Path dir, String name, long ageMillis) throws IOException {
        Path p = Files.writeString(dir.resolve(name), "{}");
        Files.setLastModifiedTime(p, FileTime.fromMillis(System.currentTimeMillis() - ageMillis));
        return p;
    }

    @Test
    void retentionKeepsNewestReportsAndLeavesOtherFilesAlone() throws IOException {
        Path dir = Files.createDirectories(root.resolve("m"));
        for (int i = 1; i <= 25; i++) {
            old(dir, name(i, i), (30 - i) * 1000L);
        }
        Files.writeString(dir.resolve("notes.txt"), "user file");
        Path userJson = old(dir, "incident-summary.json", 500_000);
        Path userTmp = old(dir, "incident-draft.tmp", 500_000);
        Path staleTmp = old(dir, name(1, 1) + "123.tmp", 120_000);
        Path freshTmp = Files.writeString(dir.resolve(name(2, 2) + "456.tmp"), "in progress");

        assertEquals(5, ReportRetention.prune(dir, 20));
        assertFalse(Files.exists(dir.resolve(name(5, 5))));
        assertTrue(Files.exists(dir.resolve(name(6, 6))));
        assertTrue(Files.exists(dir.resolve(name(25, 25))));
        assertTrue(Files.exists(dir.resolve("notes.txt")));
        assertTrue(Files.exists(userJson), "a file that only shares the prefix is not ours to delete");
        assertTrue(Files.exists(userTmp));
        assertFalse(Files.exists(staleTmp));
        assertTrue(Files.exists(freshTmp));
    }

    @Test
    void sameSecondReportsAreOrderedByCreationNotByRandomId() throws IOException {
        ReportStore store = new ReportStore(root);
        String first = name(0, 0xfff);
        String second = name(0, 0xaaa);
        store.write("ties", first, new JsonObject(), 1);
        store.write("ties", second, new JsonObject(), 1);
        assertFalse(Files.exists(store.folder("ties").resolve(first)));
        assertTrue(Files.exists(store.folder("ties").resolve(second)));
    }

    @Test
    void newReportOutranksEarlierSessionsEvenIfTheClockWentBack() throws IOException {
        ReportStore store = new ReportStore(root);
        Path dir = Files.createDirectories(store.folder("rollback"));
        for (int i = 0; i < 3; i++) {
            old(dir, name(30 + i, i), -3_600_000L - i);
        }
        String fresh = name(0, 0xabc);
        assertNull(store.write("rollback", fresh, new JsonObject(), 3));

        assertTrue(Files.exists(dir.resolve(fresh)));
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals(3, files.count());
        }
    }

    @Test
    void crashCompanionSurvivesAnOlderFailureWrittenAfterIt() throws IOException {
        ReportStore store = new ReportStore(root);
        String failure = name(0, 1);
        String crash = name(1, 2);
        store.reserve(failure, false);
        store.reserve(crash, true);
        store.write("one", crash, new JsonObject(), 1);
        store.write("one", failure, new JsonObject(), 1);

        assertTrue(Files.exists(store.folder("one").resolve(crash)), "Minecraft's report points at this file");
        assertFalse(Files.exists(store.folder("one").resolve(failure)));
    }

    @Test
    void crashCompanionSurvivesANewerFailureWrittenBeforeIt() throws IOException {
        ReportStore store = new ReportStore(root);
        String crash = name(0, 1);
        String failure = name(1, 2);
        store.reserve(crash, true);
        store.reserve(failure, false);
        store.write("one", failure, new JsonObject(), 1);
        store.write("one", crash, new JsonObject(), 1);

        assertTrue(Files.exists(store.folder("one").resolve(crash)));
        assertTrue(Files.exists(store.folder("one").resolve(failure)), "nothing newer is deleted to make room");
    }

    @Test
    void textCutInsideAnEmojiStillWrites() throws IOException {
        ReportStore store = new ReportStore(root);
        JsonObject report = new JsonObject();
        report.addProperty("cut", "half \uD83D");
        report.addProperty("whole", "ok \uD83D\uDE00");
        String name = IncidentIds.fileName(Instant.now(), "0123456789ab");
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
