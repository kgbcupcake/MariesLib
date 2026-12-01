package dev.marie.framework.diagnostics.capture;

import dev.marie.framework.api.ApiStatus;

import javax.annotation.Nullable;

/** A failure reported next to a crash's own exception, e.g. a NeoForge mod-loading issue. */
@ApiStatus.Internal
public record RelatedFailure(@Nullable String modId, Throwable cause) {}
