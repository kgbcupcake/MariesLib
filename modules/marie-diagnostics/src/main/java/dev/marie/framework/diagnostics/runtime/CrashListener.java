package dev.marie.framework.diagnostics.runtime;

import dev.marie.framework.api.ApiStatus;
import dev.marie.framework.diagnostics.CrashReportListener;
import dev.marie.framework.diagnostics.service.CrashTicket;
import dev.marie.framework.diagnostics.service.DiagnosticsService;
import dev.marie.framework.diagnostics.capture.RelatedFailure;
import net.minecraft.CrashReport;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.neoforgespi.language.IModInfo;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

@ApiStatus.Internal
public final class CrashListener implements CrashReportListener {

    public static final String SYSTEM_DETAIL = "MariesLib Incident";

    @Nullable
    @Override
    public PendingCrash prepare(CrashReport report) {
        DiagnosticsService service = DiagnosticsRuntime.service();
        CrashTicket ticket = service.prepareCrash(report.getException(), loadingFailures());
        if (ticket == null) {
            return null;
        }
        report.getSystemReport().setDetail(SYSTEM_DETAIL, ticket.id() + " (config/" + ticket.displayPath() + ")");
        return file -> service.completeCrash(ticket, String.valueOf(file.getFileName()), "CRASH");
    }

    private static List<RelatedFailure> loadingFailures() {
        List<RelatedFailure> out = new ArrayList<>();
        try {
            for (ModLoadingIssue issue : ModLoader.getLoadingErrors()) {
                if (issue.cause() != null) {
                    IModInfo mod = issue.affectedMod();
                    out.add(new RelatedFailure(mod == null ? null : mod.getModId(), issue.cause()));
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }
}
