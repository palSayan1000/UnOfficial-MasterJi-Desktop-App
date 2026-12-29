package dev.masterji.desktop.windows;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HICON;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.win32.StdCallLibrary;
import dev.masterji.desktop.notifications.DesktopAlert;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** One icon for both background operation and Windows notification delivery. */
final class TrayIcon implements AutoCloseable {
    /** Minimal binding to the Windows notification area. */
    @SuppressWarnings("java:S100") // The exported Shell32 symbol is case-sensitive.
    private interface Shell extends StdCallLibrary {
        /** Binds the notification area API when the tray is first used. */
        Shell INSTANCE = Native.load("shell32", Shell.class);

        /** Adds, updates or removes the icon described by the supplied notification data. */
        boolean Shell_NotifyIconW(int message, @NotNull Pointer data);
    }

    /** Window message for tray mouse events and balloon clicks. */
    static final int ACTIVATE = 0x8003;

    /** Message sent by a second launch to reveal the existing instance. */
    static final int RESTORE = 0x8004;

    /** Removes temporary icons once a notification expires. */
    static final int EXPIRY_TIMER = 2;

    /** Registers a new notification icon. */
    private static final int ADD = 0;

    /** Updates an existing icon with a balloon. */
    private static final int MODIFY = 1;

    /** Deletes this icon from the notification area. */
    private static final int REMOVE = 2;

    /** Requests callback messages, an icon and a tooltip. */
    private static final int ICON_FLAGS = 1 | 2 | 4; // callback, icon, tooltip

    /** Shell notification sent when the user selects a balloon. */
    private static final int BALLOON_CLICK = 0x405;

    /** Window receiving Shell notifications. */
    private final HWND owner;

    /** Registered message emitted when Explorer recreates the taskbar. */
    private final int explorerRestart = User32.INSTANCE.RegisterWindowMessage("TaskbarCreated");

    /** Owned NOTIFYICONDATAW buffer using the Windows x64 layout. */
    private final Memory data = new Memory(976); // NOTIFYICONDATAW on Windows x64

    /** True after Explorer accepts the icon. */
    private boolean registered;

    /** Keeps the restore icon alive while the main window is hidden. */
    private boolean hidden;

    /** One-shot action associated with the current release alert. */
    private @Nullable Runnable balloonAction;

    /** Allocates the x64 notification structure. The owner retains ownership of the icon handle. */
    TrayIcon(@NotNull HWND owner, @NotNull HICON icon) {
        this.owner = owner;
        data.clear();
        data.setInt(0, (int) data.size());
        data.setPointer(8, owner.getPointer());
        data.setInt(16, 1);
        data.setInt(24, ACTIVATE);
        data.setPointer(32, icon.getPointer());
        data.setWideString(40, "MasterJi — click to restore");
    }

    /** Registers the icon on first use and remembers whether Windows accepted it. */
    private boolean register() {
        if (!registered) {
            data.setInt(20, ICON_FLAGS);
            registered = Shell.INSTANCE.Shell_NotifyIconW(ADD, data);
        }
        return registered;
    }

    /** Submits fixed notification text to Windows. A successful submission can still be muted by the OS. */
    boolean show(@NotNull DesktopAlert alert) {
        return show(alert.title(), alert.body(), null);
    }

    /** Associates only the current release balloon with its confirmation prompt. */
    boolean showUpdate(@NotNull String version, @NotNull Runnable action) {
        return show("Update available", "MasterJi " + version
                + " is available. Click to view the Windows download on GitHub.", action);
    }

    /** Associates the click action only with an accepted notification, never with a normal tray click. */
    private boolean show(@NotNull String title, @NotNull String body, @Nullable Runnable action) {
        if (body.length() >= 256 || "MasterJi · ".length() + title.length() >= 64 || !register()) return false;
        data.setInt(20, 0x10); // NIF_INFO
        data.setWideString(304, body); // WCHAR szInfo[256]
        data.setWideString(820, "MasterJi · " + title); // WCHAR szInfoTitle[64]
        data.setInt(948, 1 | 0x80); // NIIF_INFO | NIIF_RESPECT_QUIET_TIME
        boolean sent = Shell.INSTANCE.Shell_NotifyIconW(MODIFY, data);
        balloonAction = sent ? action : null;
        WindowApi.API.SetTimer(owner, EXPIRY_TIMER, 60000, null);
        return sent;
    }

    /** Hides the window only after the tray icon provides a working way to restore it. */
    void hide() {
        if (!hidden && register()) {
            hidden = true;
            User32.INSTANCE.ShowWindow(owner, 0);
        }
    }

    /** Removes a temporary notification icon while preserving a minimized window’s restore action. */
    void expire() {
        WindowApi.API.KillTimer(owner, EXPIRY_TIMER);
        balloonAction = null;
        if (!hidden) remove();
    }

    /** Handles activation and Explorer restart messages. Returns true when the window was restored. */
    boolean process(int message, int event) {
        boolean click = message == ACTIVATE && (event == 0x202 || event == 0x205 || event == BALLOON_CLICK);
        boolean restarted = explorerRestart != 0 && message == explorerRestart;
        if (restarted) {
            registered = false;
            if (!hidden) return false;
        }
        if (!click && !restarted && message != RESTORE) return false;
        Runnable action = click && event == BALLOON_CLICK ? balloonAction : null;
        remove();
        User32.INSTANCE.ShowWindow(owner, WindowApi.API.IsIconic(owner) ? 9 : 5);
        User32.INSTANCE.SetForegroundWindow(owner);
        if (action != null) action.run();
        return true;
    }

    /** Forgets the registration even if Explorer already discarded the icon. */
    private void remove() {
        balloonAction = null;
        if (registered) Shell.INSTANCE.Shell_NotifyIconW(REMOVE, data);
        registered = false;
        hidden = false;
    }

    /** Cancels the expiry timer and frees the native notification buffer. */
    @Override
    public void close() {
        WindowApi.API.KillTimer(owner, EXPIRY_TIMER);
        remove();
        data.close();
    }
}
