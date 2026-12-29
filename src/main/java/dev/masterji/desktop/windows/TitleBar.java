package dev.masterji.desktop.windows;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import org.jetbrains.annotations.NotNull;

/** Styles the native caption while preserving Windows system buttons, snapping and the system menu. */
final class TitleBar {
    /** Windows 11 attribute for the caption background. */
    private static final int CAPTION_COLOR = 35;

    /** Windows 11 attribute for the caption text. */
    private static final int TEXT_COLOR = 36;

    /** Dashboard orange #DC8035 stored as a Win32 COLORREF in blue, green, red order. */
    private static final int ORANGE = 0x003580DC;

    /** Dark text provides contrast against the orange background. */
    private static final int DARK_TEXT = 0x00111111;

    /** Desktop Window Manager binding for per-window colors. */
    @SuppressWarnings("java:S100") // JNA must resolve the exact exported Windows function.
    private interface Dwm extends StdCallLibrary {
        /** Links to the Windows compositor only when a native window has been created. */
        Dwm INSTANCE = Native.load("dwmapi", Dwm.class);

        /** Returns a failing HRESULT on Windows versions without the requested attribute. */
        int DwmSetWindowAttribute(@NotNull HWND window, int attribute, @NotNull IntByReference color, int size);
    }

    /** The caption has no state outside its native window. */
    private TitleBar() {}

    /** Leaves Windows defaults intact if the compositor does not support custom caption colors. */
    static boolean apply(@NotNull HWND window) {
        int status = Dwm.INSTANCE.DwmSetWindowAttribute(window, CAPTION_COLOR,
                new IntByReference(ORANGE), Integer.BYTES);
        if (status < 0) return false;

        return Dwm.INSTANCE.DwmSetWindowAttribute(window, TEXT_COLOR,
                new IntByReference(DARK_TEXT), Integer.BYTES) >= 0;
    }
}
