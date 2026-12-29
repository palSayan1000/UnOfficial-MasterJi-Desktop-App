package dev.masterji.desktop.windows;

import com.sun.jna.WString;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import dev.masterji.desktop.updates.UpdateChecker;
import dev.masterji.desktop.updates.UpdateSchedule;
import dev.masterji.desktop.updates.UpdateChecker.Available;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.util.function.Consumer;

import static dev.masterji.desktop.windows.WindowApi.API;

/** Connects the release checker to the system menu, timer and tray on the owning Windows thread. */
final class WindowUpdates implements AutoCloseable {
    /** Posted when a worker result is ready for the UI thread. */
    static final int READY = 0x8007;

    /** Timer reserved for automatic release checks. */
    static final int TIMER = 3;

    /** Window that owns the menu, timer and confirmation prompt. */
    private final HWND owner;

    /** Disables background checks for diagnostics and for users who opted out. */
    private final boolean automatic;

    /** Installed version displayed in update prompts. */
    private final String version;

    /** Coalesces background requests and delivers results to this window. */
    private final UpdateChecker checker;

    /** Restores the next automatic check after a restart. */
    private final UpdateSchedule schedule;

    /** Queues a confirmed GitHub release in the default browser. */
    private final Consumer<URI> openExternal;

    /** Schedules automatic checks when enabled for long-running tray sessions. */
    WindowUpdates(@NotNull HWND owner, @NotNull Path directory, @NotNull String repository,
                  @NotNull String version, boolean automatic, @NotNull Consumer<URI> openExternal) {
        this.owner = owner;
        this.version = version;
        this.automatic = automatic;
        this.openExternal = openExternal;
        schedule = new UpdateSchedule(directory, Clock.systemUTC());
        checker = new UpdateChecker(repository, version, directory,
                () -> User32.INSTANCE.PostMessage(owner, READY, null, null));
        onTimer();
    }

    /** Re-arms the Windows timer for the remaining interval after a restart or an early wake-up. */
    void onTimer() {
        if (!automatic) {
            return;
        }

        int delay = schedule.remainingMillis();
        if (delay == 0) {
            delay = schedule.recordAttempt();
            checker.check(false);
        }

        API.SetTimer(owner, TIMER, delay, null);
    }

    /** Shares any running request without changing the automatic schedule. */
    void checkNow() {
        checker.check(true);
    }

    /** Presents manual results immediately. A background result only creates a quiet, clickable tray alert. */
    void present(boolean enabled, @Nullable TrayIcon tray) {
        checker.take(enabled).ifPresent(notice -> {
            switch (notice.result()) {
                case Available update -> {
                    if (notice.manual()) {
                        checker.announced(update);
                        offer(update);
                    } else if (tray != null && tray.showUpdate(update.version(), () -> offer(update))) {
                        checker.announced(update);
                    }
                }
                case UpdateChecker.Status status -> {
                    String message = switch (status) {
                        case CURRENT -> "MasterJi " + version + " is up to date.";
                        case NO_RELEASE -> "No public stable release was found on GitHub. Installed version " + version + ".";
                        case FAILED -> "Could not check GitHub for updates. Please try again later.";
                    };
                    API.MessageBoxW(owner, new WString(message), new WString("MasterJi updates"), 0x40);
                }
            }
        });
    }

    /** Uses a local prompt and opens the exact release page only after a positive user action. */
    private void offer(@NotNull Available update) {
        String message = "MasterJi " + update.version() + " is available. You have " + version
                + ".\n\nOpen the GitHub release page to download the Windows update?";
        int answer = API.MessageBoxW(owner, new WString(message), new WString("MasterJi update available"),
                0x04 | 0x40); // MB_YESNO | MB_ICONINFORMATION
        if (answer == 6) openExternal.accept(update.page()); // IDYES
    }

    /** Stops background work while the owner handle is still valid. */
    @Override
    public void close() {
        API.KillTimer(owner, TIMER);
        checker.close();
    }
}
