package dev.masterji.desktop.windows;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.Win32Exception;
import com.sun.jna.platform.win32.WinDef.HDC;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.RECT;
import dev.masterji.desktop.session.DesktopSession;
import dev.masterji.desktop.ui.StatusScreen;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import static dev.masterji.desktop.session.DesktopSession.State.ONLINE;
import static dev.masterji.desktop.windows.WindowApi.API;

/** Paints the local status screen and handles keyboard and mouse input while the page is unavailable. */
final class RecoveryScreen {
    /** Window whose client area is shared with WebView2. */
    private final HWND window;

    /** User32 entry points shared by windows on this thread. */
    private static final User32 USER = User32.INSTANCE;

    /** Local renderer and hit targets shown while the browser is unavailable. */
    private final StatusScreen screen = new StatusScreen();

    /** Queues a retry after the current input message has returned. */
    private final Runnable retry;

    /** Hands a dashboard link to the default browser. */
    private final Runnable openBrowser;

    /** Binds the two status actions without giving the renderer access to the browser. */
    RecoveryScreen(@NotNull HWND window, @NotNull Runnable retry, @NotNull Runnable openBrowser) {
        this.window = window;
        this.retry = retry;
        this.openBrowser = openBrowser;
    }

    /** Updates the local controls and gives an error screen keyboard focus. */
    void show(DesktopSession.@NotNull State state) {
        screen.show(state);
        invalidate();
        if (screen.error()) {
            USER.SetFocus(window);
        }
    }

    /** Requests a new frame only while the native screen owns the client area. */
    void invalidate() {
        if (screen.state() != ONLINE) {
            USER.InvalidateRect(window, null, false);
        }
    }

    /** Blits a DPI-aware status frame inside a balanced BeginPaint and EndPaint pair. */
    void paint() {
        try (var ps = new Memory(80)) { // PAINTSTRUCT on Win64
            HDC dc = API.BeginPaint(window, ps);
            if (dc == null) {
                throw new Win32Exception(Native.getLastError());
            }
            try {
                RECT area = new RECT();
                USER.GetClientRect(window, area);
                if (area.right > 0 && area.bottom > 0 && screen.state() != ONLINE) {
                    var image = screen.render(area.right, area.bottom, API.GetDpiForWindow(window));
                    WindowApi.blit(dc, image);
                }
            } finally {
                API.EndPaint(window, ps);
            }
        }
    }

    /** Decodes the client coordinates packed in WM_LBUTTONUP. */
    void click(int coordinates) {
        activate(screen.hit((short) coordinates, (short) (coordinates >>> 16)));
    }

    /** Handles Tab, Enter and Space on an error screen. */
    void onKey(int key) {
        if (screen.error() && key == 9) {
            screen.toggleFocus();
            invalidate();
        } else if (screen.error() && (key == 13 || key == 32)) {
            activate(screen.focus());
        }
    }

    /** Dispatches a recovery action. A click outside the controls supplies null. */
    private void activate(StatusScreen.@Nullable Action action) {
        if (action == StatusScreen.Action.RETRY) {
            retry.run();
        } else if (action == StatusScreen.Action.BROWSER) {
            openBrowser.run();
        }
    }
}
