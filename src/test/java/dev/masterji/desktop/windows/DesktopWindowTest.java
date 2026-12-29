package dev.masterji.desktop.windows;

import com.sun.jna.platform.win32.User32;
import dev.masterji.desktop.config.DesktopConfig;
import dev.masterji.desktop.notifications.NotificationSettings;
import dev.masterji.desktop.session.DesktopSession;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises the hidden Win32 host without opening a browser or accessing the user's profile. */
@EnabledOnOs(OS.WINDOWS)
class DesktopWindowTest {
    /** The diagnostic must override automatic checks even when they are enabled in configuration. */
    private static final DesktopConfig CONFIG = new Settings(URI.create("https://www.masterji.co/dashboard"),
            Duration.ofSeconds(30), "example/desktop", true);

    /** Supplies an isolated configuration without booting Quarkus. */
    private record Settings(@NotNull URI dashboard, @NotNull Duration startupTimeout,
                            @NotNull String updateRepository, boolean automaticUpdates) implements DesktopConfig {}

    /** A second check must register the same window class and start with an empty message queue. */
    @Test
    void windowChecksCanRunTwiceWithoutCreatingAProfileOrUpdateMarker(@TempDir Path directory) {
        Path profile = directory.resolve("unused");
        DesktopWindow.run(CONFIG, LaunchMode.WINDOW_TEST, "1.0.0", profile);
        DesktopWindow.run(CONFIG, LaunchMode.WINDOW_TEST, "1.0.0", profile);
        assertFalse(Files.exists(profile));
    }

    /** Failure before the message loop starts must still release the native window and class. */
    @Test
    void startupFailureReleasesTheWindowAndAllowsAnotherLaunch(@TempDir Path directory) {
        var invalid = new Settings(CONFIG.dashboard(), Duration.ZERO, CONFIG.updateRepository(), true);
        var error = assertThrows(IllegalArgumentException.class,
                () -> DesktopWindow.run(invalid, LaunchMode.WINDOW_TEST, "1.0.0", directory));
        assertEquals("Startup timeout must be positive", error.getMessage());

        try (var window = new NativeWindow()) {
            var handle = window.create(LaunchMode.WINDOW_TEST);
            assertTrue(User32.INSTANCE.IsWindow(handle));
        }
    }

    /** Windows can set low command bits. Standard commands must still fall through to DefWindowProc. */
    @Test
    void menuHandlesMuteAndLeavesStandardWindowsCommandsAlone(@TempDir Path directory) {
        var preference = new NotificationSettings(directory);
        try (var window = new NativeWindow()) {
            var handle = window.create(LaunchMode.WINDOW_TEST);
            try (var menu = new WindowMenu(handle, window.icon(), directory);
                 var browser = new BrowserHost(handle, CONFIG, LaunchMode.WINDOW_TEST, directory, menu::activity);
                 var updates = new WindowUpdates(handle, directory, CONFIG.updateRepository(),
                         "1.0.0", false, browser::openExternal)) {
                assertFalse(menu.command(0xf060, browser, updates)); // SC_CLOSE
                assertTrue(preference.enabled());

                assertTrue(menu.command(WindowMenu.NOTIFICATIONS | 0xf, browser, updates));
                assertFalse(preference.enabled());
                assertTrue(menu.command(WindowMenu.NOTIFICATIONS, browser, updates));
                assertTrue(preference.enabled());

                updates.onTimer();
                assertFalse(Files.exists(directory.resolve("last-update-check")));
            }
        }
    }

    /** Recovery controls ignore online input and let keyboard users choose either action after a failure. */
    @Test
    void recoveryKeysAreActiveOnlyOnAnErrorScreen() {
        var actions = new ArrayList<String>();
        try (var window = new NativeWindow()) {
            var handle = window.create(LaunchMode.WINDOW_TEST);
            var recovery = new RecoveryScreen(handle, () -> actions.add("retry"), () -> actions.add("browser"));
            recovery.show(DesktopSession.State.NETWORK_ERROR);
            recovery.onKey(13);
            recovery.onKey(9);
            recovery.onKey(32);
            recovery.click(-1);
            recovery.show(DesktopSession.State.ONLINE);
            recovery.onKey(13);
            assertEquals(List.of("retry", "browser"), actions);
        }
    }
}
