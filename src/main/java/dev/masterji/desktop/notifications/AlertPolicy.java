package dev.masterji.desktop.notifications;

import org.jetbrains.annotations.NotNull;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Optional;

/** A bounded, per-category cooldown survives page reloads for the current desktop session. */
public final class AlertPolicy {
    /** Last accepted time for each alert category in this session. */
    private final EnumMap<DesktopAlert, Instant> lastSent = new EnumMap<>(DesktopAlert.class);

    /** Time source for checking independent cooldowns. */
    private final Clock clock;

    /** Uses the supplied clock for deterministic per-category cooldowns. */
    public AlertPolicy(@NotNull Clock clock) {
        this.clock = clock;
    }

    /** Returns an alert only for known events outside their cooldown. Acceptance starts the next cooldown. */
    public @NotNull Optional<DesktopAlert> accept(@NotNull String message) {
        DesktopAlert alert = switch (message) {
            case "mj:notice" -> DesktopAlert.NOTICE;
            case "mj:message" -> DesktopAlert.MESSAGE;
            case "mj:space" -> DesktopAlert.SPACE;
            case "mj:class" -> DesktopAlert.CLASS;
            case "mj:deadline" -> DesktopAlert.DEADLINE;
            default -> null;
        };
        if (alert == null) return Optional.empty();
        Instant now = clock.instant();
        Duration cooldown = switch (alert) {
            case DEADLINE -> Duration.ofMinutes(15);
            case CLASS, SPACE -> Duration.ofMinutes(2);
            default -> Duration.ofSeconds(30);
        };
        var last = lastSent.get(alert);
        if (last != null && now.isBefore(last.plus(cooldown))) return Optional.empty();
        lastSent.put(alert, now);
        return Optional.of(alert);
    }
}
