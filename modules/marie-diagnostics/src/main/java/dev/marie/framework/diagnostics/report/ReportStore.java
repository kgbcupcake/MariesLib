package dev.marie.framework.diagnostics.report;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.marie.framework.api.ApiStatus;
import dev.marie.framework.diagnostics.registry.ModIds;
import dev.marie.framework.util.MarieFiles;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@ApiStatus.Internal
public final class ReportStore {

    public static final String FOLDER = "crash-reports";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping()
            .serializeNulls().create();

    private final Path root;
    private final AtomicLong sequence = new AtomicLong();
    private final Map<String, Long> order = new ConcurrentHashMap<>();
    private final Set<String> pinned = ConcurrentHashMap.newKeySet();
    private final ReportRetention.Session session = new ReportRetention.Session() {
        @Override
        public Long order(String fileName) {
            return order.get(fileName);
        }

        @Override
        public boolean pinned(String fileName) {
            return pinned.contains(fileName);
        }
    };

    public ReportStore(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    /** Records a report's place in this session's creation order; pinned reports are never pruned. */
    public void reserve(String fileName, boolean pin) {
        order.computeIfAbsent(fileName, k -> sequence.incrementAndGet());
        if (pin) {
            pinned.add(fileName);
        }
    }

    public Path folder(String modId) {
        ModIds.require(modId, "ReportStore");
        Path dir = root.resolve(modId).resolve(FOLDER).normalize();
        if (!dir.startsWith(root)) {
            throw new IllegalArgumentException("ReportStore: " + dir + " is outside " + root);
        }
        return dir;
    }

    public String displayPath(String modId, String fileName) {
        return modId + "/" + FOLDER + "/" + fileName;
    }

    public String write(String modId, String fileName, JsonObject report, int retention) throws IOException {
        if (!IncidentIds.isReportFile(fileName)) {
            throw new IllegalArgumentException("ReportStore: bad report file name " + fileName);
        }
        Path dir = folder(modId);
        String json = wellFormed(GSON.toJson(report));
        reserve(fileName, false);
        MarieFiles.writeAtomically(dir.resolve(fileName), w -> w.write(json));
        try {
            ReportRetention.prune(dir, retention, session);
            return null;
        } catch (IOException | RuntimeException e) {
            return "retention cleanup failed in " + dir + ": " + e;
        }
    }

    static String wellFormed(String s) {
        StringBuilder out = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isSurrogate(c)) {
                continue;
            }
            if (Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                i++;
                continue;
            }
            if (out == null) {
                out = new StringBuilder(s);
            }
            out.setCharAt(i, '\uFFFD');
        }
        return out == null ? s : out.toString();
    }

    public Path root() {
        return root;
    }
}
