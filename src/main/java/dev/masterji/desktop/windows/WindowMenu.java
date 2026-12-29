package dev.masterji.desktop.windows;

import com.sun.jna.Native;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.Win32Exception;
import com.sun.jna.platform.win32.WinDef.HICON;
import com.sun.jna.platform.win32.WinDef.HMENU;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinUser;
import dev.masterji.desktop.notifications.AlertPolicy;
import dev.masterji.desktop.notifications.DesktopAlert;
import dev.masterji.desktop.notifications.NotificationSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;

import static dev.masterji.desktop.windows.WindowApi.API;

/** Adds MasterJi actions to Alt+Space and keeps the tray and notification preference in sync. */
final class WindowMenu implements AutoCloseable {
    /** System menu command for returning to the dashboard. */
    private static final int HOME = 0x1010;

    /** Opens the dashboard in the default browser. */
    private static final int BROWSER = 0x1020;

    /** Moves the window to the notification area. */
    private static final int HIDE = 0x1030;

    /** Opens the cohort directory without joining a room. */
    private static final int SPACES = 0x1040;

    /** Toggles desktop alerts for this Windows user. */
    static final int NOTIFICATIONS = 0x1050;

    /** Requests a sample alert even when automatic alerts are muted. */
    private static final int TEST_ALERT = 0x1060;

    /** Requests an immediate release check even if automatic checks are disabled. */
    private static final int CHECK_COMMAND = 0x1070;

    /** Win32 flag for a checked menu item. */
    private static final int CHECKED = 8;

    /** Window that owns the system menu and receives tray callbacks. */
    private final HWND owner;

    /** Windows destroys this menu with its parent window. */
    private final HMENU menu;

    /** Notification icon available when Windows loads the application logo. */
    private final @Nullable TrayIcon tray;

    /** Per-category cooldowns retained across page reloads. */
    private final AlertPolicy alerts = new AlertPolicy(Clock.systemUTC());

    /** On-disk mute preference shared by successive launches. */
    private final NotificationSettings notificationSettings;

    /** Menu check state applied to both page and release notifications. */
    private boolean notificationsEnabled;

    /** Installs the commands before allocating the optional tray icon. */
    WindowMenu(@NotNull HWND owner, @Nullable HICON icon, @NotNull Path settings) {
        this.owner = owner;
        notificationSettings = new NotificationSettings(settings);
        notificationsEnabled = notificationSettings.enabled();
        menu = API.GetSystemMenu(owner, false);
        if (menu == null) {
            throw new Win32Exception(Native.getLastError());
        }

        separator();
        append(HOME, "MasterJi &dashboard");
        append(SPACES, "Voice &Spaces / Town Halls");
        append(BROWSER, "Open in &browser");
        if (icon != null) {
            separator();
            append(NOTIFICATIONS, "&Desktop notifications");
            updateCheckmark();
            append(TEST_ALERT, "Test notification");
            append(HIDE, "Minimize to &tray");
        }
        append(CHECK_COMMAND, "Check for &updates…");
        tray = icon == null ? null : new TrayIcon(owner, icon);
    }

    /** Groups related commands beneath the standard Windows items. */
    private void separator() {
        API.AppendMenuW(menu, 0x800, 0, null);
    }

    /** Installs one command using the Unicode Windows API. */
    private void append(int command, @NotNull String label) {
        if (!API.AppendMenuW(menu, 0, command, new WString(label))) {
            throw new IllegalStateException("Could not install the menu item " + label);
        }
    }

    /** Ignores the four low bits reserved by Windows and passes standard commands back to the OS. */
    boolean command(int value, @NotNull BrowserHost browser, @NotNull WindowUpdates updates) {
        switch (value & 0xfff0) {
            case HOME -> browser.requestHome();
            case CHECK_COMMAND -> updates.checkNow();
            case HIDE -> hideToTray();
            case BROWSER -> browser.openInBrowser();
            case SPACES -> browser.openSpaces();
            case NOTIFICATIONS -> toggleNotifications();
            case TEST_ALERT -> testNotification();
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Handles Explorer and tray messages, including restore requests from a second launch. */
    boolean process(int message, int event) {
        if (tray != null) {
            return tray.process(message, event);
        }
        if (message != TrayIcon.RESTORE) {
            return false;
        }

        User32.INSTANCE.ShowWindow(owner, API.IsIconic(owner) ? WinUser.SW_RESTORE : WinUser.SW_SHOW);
        User32.INSTANCE.SetForegroundWindow(owner);
        return true;
    }

    /** Removes a temporary icon after Windows has displayed the alert. */
    void expire() {
        if (tray != null) {
            tray.expire();
        }
    }

    /** Applies the same mute setting to background update alerts and page activity. */
    void presentUpdate(@NotNull WindowUpdates updates) {
        updates.present(notificationsEnabled, tray);
    }

    /** Accepts only supported, rate-limited events while desktop alerts are enabled. */
    void activity(@NotNull String message) {
        if (notificationsEnabled && tray != null) {
            alerts.accept(message).ifPresent(tray::show);
        }
    }

    /** Reports a failed tray submission immediately for the explicit test command. */
    private void testNotification() {
        if (tray == null || !tray.show(DesktopAlert.TEST)) {
            WindowApi.info(owner, "Windows could not display a test notification.");
        }
    }

    /** Hides the window only when the user can restore it from the tray. */
    private void hideToTray() {
        if (tray != null) {
            tray.hide();
        }
    }

    /** Updates the menu only after the mute preference has been saved. */
    private void toggleNotifications() {
        try {
            notificationSettings.setEnabled(!notificationsEnabled);
            notificationsEnabled = !notificationsEnabled;
            updateCheckmark();
        } catch (IOException _) {
            WindowApi.info(owner, "Could not save the notification preference.");
        }
    }

    /** Reflects the saved preference when the menu opens again. */
    private void updateCheckmark() {
        API.CheckMenuItem(menu, NOTIFICATIONS, notificationsEnabled ? CHECKED : 0);
    }

    /** Removes any remaining tray icon before Windows releases the owner and its logo. */
    @Override
    public void close() {
        if (tray != null) {
            tray.close();
        }
    }
}
