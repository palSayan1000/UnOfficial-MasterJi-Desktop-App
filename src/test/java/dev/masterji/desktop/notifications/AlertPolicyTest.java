package dev.masterji.desktop.notifications;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

/** Uses a fixed clock to exercise the local alert policy without a Windows tray. */
class AlertPolicyTest {
    /** Fixed clock keeps repeated test events within one cooldown. */
    private final AlertPolicy policy = new AlertPolicy(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

    /** Treats unknown page messages as untrusted input, including strings with a valid prefix. */
    @Test
    void ignoresArbitraryTextAndUnrecognizedCommands() {
        for (var input : new String[]{"mj:test", "mj:message:private text", "mj:no-spaces", "notice", ""}) {
            assertTrue(policy.accept(input).isEmpty());
        }
    }

    /** Checks that a noisy Space cannot suppress an unrelated notice. */
    @Test
    void suppressesRepeatedAlertsWithoutMutingOtherCategories() {
        assertEquals(DesktopAlert.SPACE, policy.accept("mj:space").orElseThrow());
        assertTrue(policy.accept("mj:space").isEmpty());
        assertEquals(DesktopAlert.MESSAGE, policy.accept("mj:message").orElseThrow());
        assertEquals(DesktopAlert.NOTICE, policy.accept("mj:notice").orElseThrow());
        assertEquals(DesktopAlert.CLASS, policy.accept("mj:class").orElseThrow());
        assertEquals(DesktopAlert.DEADLINE, policy.accept("mj:deadline").orElseThrow());
    }

    /** Verifies each cooldown at the millisecond boundary without sleeping. */
    @Test
    void repeatedEventsStaySuppressedUntilTheExactCooldownBoundary() {
        var clock = new TestClock();
        var alerts = new AlertPolicy(clock);
        for (DesktopAlert alert : DesktopAlert.values()) {
            if (alert == DesktopAlert.TEST) continue;
            long seconds = switch (alert) {
                case SPACE, CLASS -> 120;
                case DEADLINE -> 900;
                default -> 30;
            };
            String event = "mj:" + alert.name().toLowerCase(java.util.Locale.ROOT);
            assertEquals(alert, alerts.accept(event).orElseThrow());
            clock.advance(Duration.ofSeconds(seconds).minusMillis(1));
            assertTrue(alerts.accept(event).isEmpty());
            clock.advance(Duration.ofMillis(1));
            assertEquals(alert, alerts.accept(event).orElseThrow());
        }
    }

    /** Web content cannot spoof a software update notification or an external link. */
    @Test
    void rejectsReleaseCommandsAndLookalikePayloads() {
        for (String event : new String[]{"mj:update", "mj:release", "mj:space ", "mj:SPACE", "mj:space\n",
                "mj:message:https://example.org", "mj:class:now", "mj:notice\0"}) {
            assertTrue(policy.accept(event).isEmpty(), event);
        }
    }

    /** Advances test time deterministically between independent alert categories. */
    private static final class TestClock extends Clock {
        /** Current simulated time for boundary checks. */
        private Instant now = Instant.EPOCH;

        /** Moves the simulated system clock forward. */
        void advance(Duration elapsed) { now = now.plus(elapsed); }

        @Override
        public ZoneId getZone() { return ZoneOffset.UTC; }

        @Override
        public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }

        @Override
        public Instant instant() { return now; }
    }

    /** Reserves a trailing null character in both Windows text buffers. */
    @Test
    void messagesFitWindowsNotificationBuffersIncludingTerminator() {
        for (DesktopAlert alert : DesktopAlert.values()) {
            assertTrue(alert.body().length() < 256);
            assertTrue(("MasterJi · " + alert.title()).length() < 64);
        }
    }
}
