package dev.masterji.desktop.updates;

import dev.masterji.desktop.updates.UpdateChecker.Available;
import dev.masterji.desktop.updates.UpdateChecker.Notice;
import dev.masterji.desktop.updates.UpdateChecker.Release;
import dev.masterji.desktop.updates.UpdateChecker.Status;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Drives the asynchronous checks without a network connection, native window or real user profile. */
class UpdateCheckerTest {
    /** Isolated release history for each test. */
    @TempDir Path directory;

    /** Counts wake-ups without requiring a Windows message loop. */
    private final Semaphore messages = new Semaphore(0);

    /** Returns an offline stable release fixture with a real numeric comparison. */
    private static @NotNull Optional<Release> release(@NotNull String version) {
        var page = URI.create("https://github.com/owner/desktop/releases/tag/v" + version);
        return Optional.of(new Release(Version.parse(version), page));
    }

    /** Simulates the native message loop taking the result after a wake-up. */
    private @NotNull Optional<Notice> receive(@NotNull UpdateChecker checker, boolean enabled)
            throws InterruptedException {
        assertTrue(messages.tryAcquire(5, TimeUnit.SECONDS), "No result delivered");
        return checker.take(enabled);
    }

    /** Acknowledging a version survives restart and never hides a genuinely newer release. */
    @Test
    void notifiesOncePerVersionAcrossRestarts() throws InterruptedException {
        try (var first = new UpdateChecker(() -> release("1.10.0"), "1.9.0", directory, messages::release)) {
            first.check(false);
            var notice = receive(first, true).orElseThrow();
            assertFalse(notice.manual());
            var update = assertInstanceOf(Available.class, notice.result());
            assertEquals("1.10.0", update.version());
            first.announced(update);
            assertTrue(first.take(true).isEmpty());
        }
        try (var restart = new UpdateChecker(() -> release("1.10.0"), "1.9.0", directory, messages::release)) {
            restart.check(false);
            assertTrue(receive(restart, true).isEmpty());
            restart.check(true);
            assertInstanceOf(Available.class, receive(restart, false).orElseThrow().result());
        }
        try (var later = new UpdateChecker(() -> release("2.0.0"), "1.9.0", directory, messages::release)) {
            later.check(false);
            assertInstanceOf(Available.class, receive(later, true).orElseThrow().result());
        }
    }

    /** Muting and failed submissions do not mark a release as delivered. */
    @Test
    void aMutedOrUnsentNotificationCanBeRetried() throws InterruptedException {
        try (var checker = new UpdateChecker(() -> release("0.2.0"), "0.1.0", directory, messages::release)) {
            checker.check(false);
            assertTrue(receive(checker, false).isEmpty());
            checker.check(false);
            assertInstanceOf(Available.class, receive(checker, true).orElseThrow().result());
            checker.check(false);
            assertInstanceOf(Available.class, receive(checker, true).orElseThrow().result());
        }
    }

    /** Stable, equal and older tags never interrupt a user or offer a downgrade. */
    @Test
    void equalAndOlderVersionsAreSilentUnlessRequested() throws InterruptedException {
        for (String version : new String[]{"1.10.0", "1.9.9", "0.99.1"}) {
            try (var checker = new UpdateChecker(() -> release(version), "1.10.0", directory, messages::release)) {
                checker.check(false);
                assertTrue(receive(checker, true).isEmpty());
                checker.check(true);
                assertEquals(Status.CURRENT, receive(checker, true).orElseThrow().result());
            }
        }
    }

    /** No release, a connection error and a successful retry produce different manual results. */
    @Test
    void failuresStayQuietAndDoNotPreventLaterChecks() throws InterruptedException {
        var calls = new AtomicInteger();
        try (var checker = new UpdateChecker(() -> switch (calls.incrementAndGet()) {
            case 1, 2 -> throw new IOException("offline");
            case 3 -> Optional.empty();
            default -> release("0.3.0");
        }, "0.1.0", directory, messages::release)) {
            checker.check(false);
            assertTrue(receive(checker, true).isEmpty());
            checker.check(true);
            assertEquals(Status.FAILED, receive(checker, true).orElseThrow().result());
            checker.check(true);
            assertEquals(Status.NO_RELEASE, receive(checker, true).orElseThrow().result());
            checker.check(false);
            assertInstanceOf(Available.class, receive(checker, true).orElseThrow().result());
        }
    }

    /** A menu click upgrades an in-flight timer check without starting another HTTP request. */
    @Test
    void coalescesManualAndTimerRequests() throws InterruptedException {
        var entered = new CountDownLatch(1);
        var unblock = new CountDownLatch(1);
        var calls = new AtomicInteger();
        try (var checker = new UpdateChecker(() -> {
            calls.incrementAndGet();
            entered.countDown();
            unblock.await();
            return release("2.0.0");
        }, "1.0.0", directory, messages::release)) {
            checker.check(false);
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            checker.check(true);
            checker.check(false);
            unblock.countDown();
            assertTrue(receive(checker, false).orElseThrow().manual());
            assertEquals(1, calls.get());
            assertTrue(checker.take(true).isEmpty());
        }
    }

    /** A pending result can become manual even after the HTTP thread has completed. */
    @Test
    void preservesManualRequestsUntilTheWindowConsumesTheResult() throws InterruptedException {
        try (var checker = new UpdateChecker(Optional::empty, "1.0.0", directory, messages::release)) {
            checker.check(false);
            assertTrue(messages.tryAcquire(5, TimeUnit.SECONDS));
            checker.check(true);
            assertEquals(new Notice(Status.NO_RELEASE, true), checker.take(false).orElseThrow());
        }
    }

    /** Closing the window interrupts outstanding work and prevents callbacks into a destroyed HWND. */
    @Test
    void closingInterruptsTheWorkerAndDiscardsLateResults() throws InterruptedException {
        var entered = new CountDownLatch(1);
        var stopped = new CountDownLatch(1);
        var checker = new UpdateChecker(() -> {
            entered.countDown();
            try {
                new CountDownLatch(1).await();
                return Optional.empty();
            } finally {
                stopped.countDown();
            }
        }, "0.1.0", directory, messages::release);
        try (checker) {
            checker.check(true);
            assertTrue(entered.await(5, TimeUnit.SECONDS));
        }
        assertTrue(stopped.await(5, TimeUnit.SECONDS));
        checker.check(true);
        assertTrue(checker.take(true).isEmpty());
        assertEquals(0, messages.availablePermits());
    }
}
