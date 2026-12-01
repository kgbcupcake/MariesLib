package dev.marie.framework.diagnostics;

import dev.marie.framework.api.ApiStatus;
import dev.marie.framework.core.MarieCore;
import net.minecraft.CrashReport;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

@ApiStatus.Internal
public final class CrashReportHooks {

    /** Used when a crash is saved before any mod constructor has registered a listener. */
    private static final String FALLBACK_LISTENER = "dev.marie.framework.diagnostics.runtime.CrashListener";
    private static final AtomicBoolean FALLBACK_TRIED = new AtomicBoolean();

    @Nullable
    private static volatile CrashReportListener listener;

    private CrashReportHooks() {}

    public static void setListener(@Nullable CrashReportListener newListener) {
        listener = newListener;
    }

    @Nullable
    public static CrashReportListener.PendingCrash prepare(CrashReport report) {
        CrashReportListener current = listener;
        if (current == null) {
            current = fallbackListener();
        }
        if (current == null) {
            return null;
        }
        try {
            return current.prepare(report);
        } catch (Throwable t) {
            logFailure("prepare", t);
            return null;
        }
    }

    public static void saved(@Nullable CrashReportListener.PendingCrash pending, Path file) {
        if (pending == null) {
            return;
        }
        try {
            pending.saved(file);
        } catch (Throwable t) {
            logFailure("write", t);
        }
    }

    @Nullable
    private static CrashReportListener fallbackListener() {
        if (!FALLBACK_TRIED.compareAndSet(false, true)) {
            return listener;
        }
        try {
            CrashReportListener created = (CrashReportListener) Class
                    .forName(FALLBACK_LISTENER, true, CrashReportHooks.class.getClassLoader())
                    .getDeclaredConstructor().newInstance();
            listener = created;
            return created;
        } catch (ClassNotFoundException e) {
            return null;
        } catch (Throwable t) {
            logFailure("early listener setup", t);
            return null;
        }
    }

    private static void logFailure(String stage, Throwable t) {
        try {
            MarieCore.LOGGER.error("[MariesLib Diagnostics] Crash companion report failed at {} stage;"
                    + " Minecraft's crash report is unaffected", stage, t);
        } catch (Throwable ignored) {
        }
    }
}
