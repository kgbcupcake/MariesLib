package dev.marie.framework.diagnostics.report;

import dev.marie.framework.api.ApiStatus;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@ApiStatus.Internal
public final class ReportRetention {

    static final long STALE_TEMP_MILLIS = 60_000L;

    /** What this game session knows about the reports it created. */
    public interface Session {

        Session NONE = new Session() {
            @Nullable
            @Override
            public Long order(String fileName) {
                return null;
            }

            @Override
            public boolean pinned(String fileName) {
                return false;
            }
        };

        /** Creation order of a report made this session, or null for a file from an earlier one. */
        @Nullable
        Long order(String fileName);

        /** True for a report something else points at, which retention must not delete. */
        boolean pinned(String fileName);
    }

    private record Candidate(Path path, String name, @Nullable Long order, FileTime modified) {}

    private static final Comparator<Candidate> OLDEST_FIRST = Comparator
            .comparing((Candidate c) -> c.order() != null)
            .thenComparing(c -> c.order() == null ? 0L : c.order())
            .thenComparing(Candidate::modified)
            .thenComparing(Candidate::name);

    private ReportRetention() {}

    public static int prune(Path dir, int keep) throws IOException {
        return prune(dir, keep, Session.NONE);
    }

    public static int prune(Path dir, int keep, Session session) throws IOException {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        List<Candidate> reports = new ArrayList<>();
        long now = System.currentTimeMillis();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path p : stream) {
                String name = p.getFileName().toString();
                if (IncidentIds.isReportFile(name)) {
                    reports.add(new Candidate(p, name, session.order(name), modified(p)));
                } else if (IncidentIds.isTempFile(name) && modified(p).toMillis() < now - STALE_TEMP_MILLIS) {
                    Files.deleteIfExists(p);
                }
            }
        }
        reports.sort(OLDEST_FIRST);
        int deleted = 0;
        for (int i = 0; i < reports.size() - keep; i++) {
            Candidate c = reports.get(i);
            if (session.pinned(c.name())) {
                continue;
            }
            try {
                if (Files.deleteIfExists(c.path())) {
                    deleted++;
                }
            } catch (IOException ignored) {
            }
        }
        return deleted;
    }

    private static FileTime modified(Path p) {
        try {
            return Files.getLastModifiedTime(p);
        } catch (IOException e) {
            return FileTime.fromMillis(0);
        }
    }
}
