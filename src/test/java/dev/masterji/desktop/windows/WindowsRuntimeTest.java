package dev.masterji.desktop.windows;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies profile placement using synthetic Windows user directories. */
class WindowsRuntimeTest {
    /** Protects saved sessions across builds while keeping different Windows accounts separate. */
    @Test
    void profileLocationIsStableAndScopedToTheWindowsUser() {
        Path root = Path.of("users");
        Path user = root.resolve("local");
        Path profile = WindowsRuntime.profile(user);
        assertEquals(user.resolve("MasterJi Desktop").resolve("WebView2"), profile);
        assertEquals(profile, WindowsRuntime.profile(user));
        assertNotEquals(profile, WindowsRuntime.profile(root.resolve("another-user")));
    }
}
