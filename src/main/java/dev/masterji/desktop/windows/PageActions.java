package dev.masterji.desktop.windows;

import com.sun.jna.platform.win32.Shell32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.time.Duration;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Keeps shell launches and modal Spaces feedback out of WebView2 callbacks. */
final class PageActions {
    /** Requests feedback when the page cannot locate a Spaces directory. */
    static final int WM_NO_SPACES = 0x8005;

    /** Queues the browser handoff outside a WebView2 callback. */
    static final int WM_OPEN_LINK = 0x8006;

    /** Ignore unsolicited or delayed replies from an earlier page. */
    private static final long REPLY_TIMEOUT = Duration.ofSeconds(5).toNanos();

    /** Window whose message queue will perform the requested shell action. */
    private final HWND owner;

    /** Forwards activity codes to the tray's notification policy. */
    private final Consumer<String> alerts;

    /** Monotonic deadline in nanoseconds for accepting a missing-directory response. */
    private long spacesRequestUntil;

    /** Validated browser destination waiting for the next message loop iteration. */
    private @Nullable URI pendingLink;

    /** Binds the action queue to the current native window. */
    PageActions(@NotNull HWND owner, @NotNull Consumer<String> alerts) {
        this.owner = owner;
        this.alerts = alerts;
    }

    /** Queues the validated URI once, even if a link also produces a popup request. */
    void openExternal(@NotNull URI destination) {
        if (pendingLink == null) {
            pendingLink = destination;
            User32.INSTANCE.PostMessage(owner, WM_OPEN_LINK, null, null);
        }
    }

    /** Clears the queued destination before invoking Windows to avoid re-entrant opens. */
    void openPendingLink() {
        URI link = pendingLink;
        pendingLink = null;
        if (link != null && Shell32.INSTANCE.ShellExecute(owner, "open",
                link.toASCIIString(), null, null, 1).longValue() <= 32) {
            WindowApi.info(owner, "Windows could not open " + link.getHost() + " in your default browser.");
        }
    }

    /** Starts one short reply window for the menu command. */
    void requestSpaces(@NotNull BooleanSupplier request) {
        spacesRequestUntil = System.nanoTime() + REPLY_TIMEOUT;
        if (!request.getAsBoolean()) {
            reportMissingSpaces();
        }
    }

    /** Consumes a Spaces reply at most once and forwards other page events to the alert policy. */
    void activity(@NotNull String message) {
        if (!"mj:no-spaces".equals(message)) {
            alerts.accept(message);
        } else if (spacesRequestUntil != 0 && System.nanoTime() - spacesRequestUntil < 0) {
            reportMissingSpaces();
        }
    }

    /** Clears the request before any subsequent page event can repeat the same feedback. */
    private void reportMissingSpaces() {
        spacesRequestUntil = 0;
        User32.INSTANCE.PostMessage(owner, WM_NO_SPACES, null, null);
    }

    /** Explains how to find a voice Space when the page has no directory link. */
    void showSpacesHelp() {
        WindowApi.info(owner, "Open your MasterJi dashboard and choose Town Halls. "
                + "A cohort must offer a voice Space before you can join.");
    }
}
