package dev.masterji.desktop.updates;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** Coalesces release checks on a virtual thread and delivers results on the owning window thread. */
public final class UpdateChecker implements AutoCloseable {
    /** A replaceable release feed so tests require no network or authentication. */
    @FunctionalInterface
    interface Source {
        /** Returns an empty result when the repository has no public stable release. */
        @NotNull Optional<Release> latest() throws IOException, InterruptedException;
    }

    /**
     * A stable release returned by the configured source.
     * @param version numeric value used for comparisons
     * @param page canonical GitHub release page
     */
    record Release(@NotNull Version version, @NotNull URI page) {}

    /** Result types available to a manual check. Background checks only report newer versions. */
    public sealed interface Result permits Status, Available {}

    /** Distinguishes an empty release feed from a network failure or an up-to-date installation. */
    public enum Status implements Result {
        /** The repository has no published stable version. */
        NO_RELEASE,

        /** The installed version is at least as recent as the available release. */
        CURRENT,

        /** The release check could not complete. */
        FAILED
    }

    /**
     * A newer version that can be offered to the user.
     * @param version display version for the Windows prompt
     * @param page GitHub release page to open after confirmation
     */
    public record Available(@NotNull String version, @NotNull URI page) implements Result {}

    /**
     * A completed check awaiting delivery to the desktop.
     * @param result release or status to present
     * @param manual true if the user requested a result, including during an automatic check
     */
    public record Notice(@NotNull Result result, boolean manual) {}

    /** Release feed queried on the worker thread. */
    private final Source source;

    /** Version bundled with the running application. */
    private final String installed;

    /** Per-user file containing the last announced version. */
    private final Path marker;

    /** Directory created on the first write, including for relative profile paths. */
    private final Path directory;

    /** Posts a native message without displaying UI on the worker thread. */
    private final Runnable wakeWindow;

    /** Single in-flight request, cleared before result delivery. */
    private @Nullable Thread worker;

    /** Completed result waiting for the window to consume it. */
    private @Nullable Result pending;

    /** Version already presented to the user. */
    private @Nullable String announced;

    /** Tracks a menu request even when it shares an automatic check. */
    private boolean manual;

    /** Blocks new work and late callbacks after window teardown. */
    private boolean closed;

    /** Creates a per-user checker. The wake callback must only queue a window message. */
    public UpdateChecker(@NotNull String repository, @NotNull String installed,
                         @NotNull Path directory, @NotNull Runnable wakeWindow) {
        this(() -> new GitHubReleases(repository).latest(), installed, directory, wakeWindow);
    }

    /** Restores the last announced version without making a missing preference fatal to startup. */
    UpdateChecker(@NotNull Source source, @NotNull String installed,
                  @NotNull Path directory, @NotNull Runnable wakeWindow) {
        this.source = source;
        this.installed = installed;
        this.wakeWindow = wakeWindow;
        this.directory = directory;
        marker = directory.resolve("announced-release");
        try {
            if (Files.isRegularFile(marker) && Files.size(marker) < 64) announced = Files.readString(marker).strip();
        } catch (IOException _) {
            // An unreadable preference must not prevent a manual check.
        }
    }

    /** Allows one outstanding request. A manual request takes priority over a scheduled one. */
    public synchronized void check(boolean userRequested) {
        if (closed) return;
        manual |= userRequested;
        if (worker != null || pending != null) return;
        worker = Thread.ofVirtual().name("masterji-release-check").start(this::fetch);
    }

    /** Keeps network and JSON work off the Win32 message loop and discards late results after close. */
    private void fetch() {
        Result result;
        try {
            var current = Version.parse(installed);
            var latest = source.latest();
            if (latest.isEmpty()) result = Status.NO_RELEASE;
            else if (latest.get().version().compareTo(current) <= 0) result = Status.CURRENT;
            else result = new Available(latest.get().version().toString(), latest.get().page());
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            result = Status.FAILED;
        } catch (IOException | RuntimeException _) {
            result = Status.FAILED;
        }
        synchronized (this) {
            worker = null;
            if (closed) return;
            pending = result;
            wakeWindow.run();
        }
    }

    /** Consumes one result, applying the current mute setting even when it changed during the request. */
    public synchronized @NotNull Optional<Notice> take(boolean notificationsEnabled) {
        if (pending == null) return Optional.empty();
        var notice = new Notice(pending, manual);
        pending = null;
        manual = false;
        if (notice.manual()) return Optional.of(notice);
        if (notificationsEnabled && notice.result() instanceof Available update
                && !update.version().equals(announced)) return Optional.of(notice);
        return Optional.empty();
    }

    /** Records a successful notification or manual prompt. A failed tray submission can be retried. */
    public synchronized void announced(@NotNull Available update) {
        announced = update.version();
        try {
            Files.createDirectories(directory);
            Files.writeString(marker, announced);
        } catch (IOException _) {
            // The in-memory marker still suppresses repeated prompts during this run.
        }
    }

    /** Cancels any request before the HWND is destroyed and drops undelivered results. */
    @Override
    public synchronized void close() {
        closed = true;
        pending = null;
        if (worker != null) worker.interrupt();
    }
}
