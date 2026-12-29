package dev.masterji.desktop.windows;

import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.LRESULT;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import com.sun.jna.platform.win32.WinUser;
import dev.masterji.desktop.config.DesktopConfig;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

/** Assembles one desktop session and routes Windows messages to their owners on the UI thread. */
final class DesktopWindow {
    /** User32 entry points shared by windows on this thread. */
    private static final User32 USER = User32.INSTANCE;

    /** Return value for a message fully processed by this window. */
    private static final LRESULT HANDLED = new LRESULT(0);

    /** Reports a window move to the browser. */
    private static final int WM_MOVE = 3;

    /** Restores keyboard focus to the active page. */
    private static final int WM_SETFOCUS = 7;

    /** Identifies the timer that fired through WPARAM. */
    private static final int WM_TIMER = 0x113;

    /** Supplies client coordinates for button hit testing. */
    private static final int WM_LBUTTONUP = 0x202;

    /** Carries the recommended bounds after a monitor scale change. */
    private static final int WM_DPICHANGED = 0x2e0;

    /** Active browser session and its local fallback surface. */
    private final BrowserHost browser;

    /** System commands, notification settings and tray callbacks. */
    private final WindowMenu menu;

    /** Release checks that belong to this window. */
    private final WindowUpdates updates;

    /** Diagnostics stay hidden and cannot activate interactive commands. */
    private final boolean interactive;

    /** Attaches only fully initialized components to the native callback. */
    private DesktopWindow(@NotNull BrowserHost browser, @NotNull WindowMenu menu,
                          @NotNull WindowUpdates updates, boolean interactive) {
        this.browser = browser;
        this.menu = menu;
        this.updates = updates;
        this.interactive = interactive;
    }

    /** Restores an existing session or runs a new one until the foreground message loop exits. */
    static void run(@NotNull DesktopConfig config, @NotNull LaunchMode mode,
                    @NotNull String version, @NotNull Path profile) {
        boolean interactive = mode == LaunchMode.RUN;
        if (interactive && NativeWindow.restoreExisting()) {
            return;
        }

        Path settings = interactive ? WindowsRuntime.appDirectory() : profile;
        try (var window = new NativeWindow()) {
            HWND handle = window.create(mode);
            try (var menu = new WindowMenu(handle, window.icon(), settings);
                 var browser = new BrowserHost(handle, config, mode, profile, menu::activity);
                 var updates = new WindowUpdates(handle, settings, config.updateRepository(), version,
                         interactive && config.automaticUpdates(), browser::openExternal)) {
                var desktop = new DesktopWindow(browser, menu, updates, interactive);
                window.run(desktop::message, () -> desktop.start(handle));
                browser.verifyDiagnostic();
            }
        }
    }

    /** Shows the interactive window only after it can handle synchronous resize and focus messages. */
    private void start(@NotNull HWND handle) {
        if (interactive) {
            USER.ShowWindow(handle, WinUser.SW_MAXIMIZE);
        }
        browser.startContent();
    }

    /** Keeps Java failures inside the native callback and defers recovery to the next message. */
    @SuppressWarnings("java:S1181") // No Java exception or error can propagate through a Win32 callback.
    private @NotNull LRESULT message(@NotNull HWND handle, int id, @NotNull WPARAM w, @NotNull LPARAM l) {
        try {
            if (interactive && menu.process(id, l.intValue())) {
                return HANDLED;
            }
            if (id == WinUser.WM_SYSCOMMAND && interactive && menu.command(w.intValue(), browser, updates)) {
                return HANDLED;
            }
            return dispatch(handle, id, w, l);
        } catch (Throwable error) {
            browser.fail(error);
            return HANDLED;
        }
    }

    /** Delivers window events, leaving standard system commands and unknown messages to Windows. */
    private @NotNull LRESULT dispatch(@NotNull HWND handle, int id, @NotNull WPARAM w, @NotNull LPARAM l) {
        switch (id) {
            case WindowUpdates.READY -> menu.presentUpdate(updates);
            case WM_TIMER -> onTimer(w.intValue());
            case WM_MOVE -> browser.onMove();
            case WinUser.WM_SIZE -> browser.onResize();
            case WinUser.WM_PAINT -> browser.recovery().paint();
            case WM_DPICHANGED -> applyDpiBounds(handle, l);
            case WM_SETFOCUS -> browser.focusBrowser();
            case WM_LBUTTONUP -> browser.recovery().click(l.intValue());
            case WinUser.WM_KEYDOWN -> browser.recovery().onKey(w.intValue());
            case PageActions.WM_NO_SPACES -> browser.actions().showSpacesHelp();
            case PageActions.WM_OPEN_LINK -> browser.actions().openPendingLink();
            case BrowserHost.WM_RETRY -> browser.returnHome();
            case BrowserHost.WM_APP_ERROR -> browser.onBrowserError();
            case WinUser.WM_CLOSE, WinUser.WM_DESTROY -> USER.PostQuitMessage(0);
            default -> {
                return USER.DefWindowProc(handle, id, w, l);
            }
        }
        return HANDLED;
    }

    /** Delivers timer ticks only to the component that registered each ID. */
    private void onTimer(int timer) {
        switch (timer) {
            case WindowUpdates.TIMER -> updates.onTimer();
            case TrayIcon.EXPIRY_TIMER -> menu.expire();
            case BrowserHost.STARTUP_TIMER -> browser.onTimeout();
            default -> { /* Windows and embedded controls may post other timers. */ }
        }
    }

    /** Applies the rectangle Windows recommends when moving between display scales. */
    private void applyDpiBounds(@NotNull HWND handle, @NotNull LPARAM bounds) {
        Pointer area = new Pointer(bounds.longValue());
        int x = area.getInt(0);
        int y = area.getInt(4);
        USER.SetWindowPos(handle, null, x, y, area.getInt(8) - x, area.getInt(12) - y, 0x14);
    }
}
