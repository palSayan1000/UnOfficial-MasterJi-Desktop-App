package dev.masterji.desktop.updates;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Exercises the five-day polling schedule without waiting for a Windows timer. */
class UpdateScheduleTest {
    /** Isolated application settings for each simulated launch. */
    @TempDir
    Path directory;

    /** Recreates a running instance at a known offset from the initial launch. */
    private UpdateSchedule launch(Duration elapsed) {
        return new UpdateSchedule(directory, Clock.fixed(Instant.EPOCH.plus(elapsed), ZoneOffset.UTC));
    }

    /** A restart must resume the original deadline, even if the app was closed for several days. */
    @Test
    void resumesTheRemainingDelayAcrossLaunches() {
        UpdateSchedule first = launch(Duration.ZERO);
        assertEquals(0, first.remainingMillis());
        assertEquals(Duration.ofDays(5).toMillis(), first.recordAttempt());
        assertEquals(Duration.ofDays(3).toMillis(), launch(Duration.ofDays(2)).remainingMillis());
    }

    /** Covers the last millisecond, exact deadline and overdue launch. */
    @Test
    void nextCheckIsDueExactlyFiveDaysLater() {
        launch(Duration.ZERO).recordAttempt();
        assertEquals(1, launch(Duration.ofDays(5).minusMillis(1)).remainingMillis());
        assertEquals(0, launch(Duration.ofDays(5)).remainingMillis());
        assertEquals(0, launch(Duration.ofDays(8)).remainingMillis());
    }

    /** A broken marker or a clock correction cannot disable future checks. */
    @Test
    void recoversFromInvalidTimestamps() throws IOException {
        for (String timestamp : new String[]{"bad", "-1", "90000000000000000000000", "12345"}) {
            Files.writeString(directory.resolve("last-update-check"), timestamp);
            assertEquals(0, launch(Duration.ZERO).remainingMillis());
        }
    }
}
