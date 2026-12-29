package dev.masterji.desktop.updates;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;

/** Keeps one five-day automatic release schedule across application launches. */
public final class UpdateSchedule {
    /** Five days fits in the signed millisecond interval accepted by the Windows timer. */
    static final int INTERVAL_MILLIS = Math.toIntExact(Duration.ofDays(5).toMillis());

    /** Per-user timestamp kept separately from the version last announced. */
    private final Path marker;

    /** Directory created on the first write, including for relative profile paths. */
    private final Path directory;

    /** Wall clock shared by the persisted timestamps and the next timer calculation. */
    private final Clock clock;

    /** Starts due on the first launch and resumes the remaining interval on later launches. */
    public UpdateSchedule(@NotNull Path directory, @NotNull Clock clock) {
        this.directory = directory;
        this.marker = directory.resolve("last-update-check");
        this.clock = clock;
    }

    /** Returns zero for a missing, expired or invalid timestamp, including a backward clock change. */
    public int remainingMillis() {
        try {
            if (!Files.isRegularFile(marker) || Files.size(marker) > 20) return 0;

            long last = Long.parseLong(Files.readString(marker).strip());
            long now = clock.millis();
            if (last < 0 || last > now) return 0;

            return (int) Math.max(0, INTERVAL_MILLIS - (now - last));
        } catch (IOException | NumberFormatException _) {
            return 0;
        }
    }

    /** Records an automatic attempt even when offline, avoiding a request on every restart. */
    public int recordAttempt() {
        try {
            Files.createDirectories(directory);
            Files.writeString(marker, Long.toString(clock.millis()));
        } catch (IOException _) {
            // The running session still uses the normal timer if the profile is read-only.
        }

        return INTERVAL_MILLIS;
    }
}
