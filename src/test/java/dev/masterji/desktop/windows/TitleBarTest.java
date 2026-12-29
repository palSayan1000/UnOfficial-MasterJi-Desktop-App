package dev.masterji.desktop.windows;

import com.sun.jna.platform.win32.User32;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises the native compositor on a hidden Windows 11 window. */
@EnabledIfSystemProperty(named = "os.name", matches = "Windows 11.*")
class TitleBarTest {
    /** Windows reports success separately for the caption background and its text. */
    @Test
    void windowsAcceptsBothCaptionColors() {
        var window = User32.INSTANCE.CreateWindowEx(0, "STATIC", "Caption test", 0x00CF0000,
                0, 0, 400, 240, null, null, null, null);
        assertNotNull(window);

        try {
            assertTrue(TitleBar.apply(window), "DWM rejected the caption or text color");
        } finally {
            User32.INSTANCE.DestroyWindow(window);
        }
    }
}
