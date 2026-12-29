package dev.masterji.desktop.windows;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.WinDef.HCURSOR;
import com.sun.jna.platform.win32.WinDef.HDC;
import com.sun.jna.platform.win32.WinDef.HICON;
import com.sun.jna.platform.win32.WinDef.HMENU;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.win32.StdCallLibrary;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/** Unicode User32 bindings used by the Windows host. Handles and pointer-sized integers follow the x64 ABI. */
@SuppressWarnings("java:S100") // JNA resolves the exact exported User32 and GDI names.
interface WindowApi extends StdCallLibrary {
    /** Shows informational messages on the owning window after the native callback returns. */
    static void info(@NotNull HWND owner, @NotNull String text) {
        API.MessageBoxW(owner, new WString(text), new WString(NativeWindow.TITLE), 0x40);
    }

    /** Native User32 exports used alongside the standard JNA bindings. */
    WindowApi API = Native.load("user32", WindowApi.class);

    /** Creates an icon from the packaged PNG. Destroy the returned handle after unregistering the window class. */
    @Nullable HICON CreateIconFromResourceEx(byte @NotNull [] image, int size, boolean icon, int version,
            int width, int height, int flags);

    /** Tests whether restoring the window also needs to undo minimization. */
    boolean IsIconic(@NotNull HWND hwnd);

    /** Sets the title for the supplied window handle. */
    boolean SetWindowTextW(@NotNull HWND hwnd, @NotNull WString title);

    /** Shows a modal Windows message and returns the selected button ID. */
    int MessageBoxW(@Nullable HWND hwnd, @NotNull WString text, @NotNull WString caption, int type);

    /** Selects DPI handling for the current thread and returns the previous context on success. */
    @Nullable Pointer SetThreadDpiAwarenessContext(@NotNull Pointer context);

    /** Starts or replaces a window timer. A null callback routes events through WM_TIMER. */
    long SetTimer(@NotNull HWND hwnd, long timerId, int milliseconds, @Nullable Pointer callback);

    /** Cancels the timer identified by the window and timer ID. */
    boolean KillTimer(@NotNull HWND hwnd, long timerId);

    /** Obtains the device context for the invalid region and fills the caller-owned paint structure. */
    @Nullable HDC BeginPaint(@NotNull HWND hwnd, @NotNull Pointer paint);

    /** Completes the paint operation using the structure passed to BeginPaint. */
    boolean EndPaint(@NotNull HWND hwnd, @NotNull Pointer paint);

    /** Reports the scaling DPI for the window’s current monitor. */
    int GetDpiForWindow(@NotNull HWND hwnd);

    /** Returns the window menu or resets it to the default when requested. */
    @Nullable HMENU GetSystemMenu(@NotNull HWND hwnd, boolean reset);

    /** Updates the check mark on a system menu command. */
    int CheckMenuItem(@NotNull HMENU menu, int itemId, int flags);

    /** Appends a command or a separator with no label to the system menu. */
    boolean AppendMenuW(@NotNull HMENU menu, int flags, long id, @Nullable WString name);

    /** Loads a shared cursor by resource ID. The system owns its lifetime. */
    @Nullable HCURSOR LoadCursorW(@Nullable Pointer instance, @NotNull Pointer cursor);

    /** GDI operations for painting the local status screen. */
    interface Graphics extends StdCallLibrary {
        /** Graphics functions for copying a recovery frame to the window. */
        Graphics GDI = Native.load("gdi32", Graphics.class);

        /** Copies bitmap scan lines to the device context using the supplied DIB header. */
        @SuppressWarnings("java:S107") // The Win32 ABI fixes the number and order of these arguments.
        int SetDIBitsToDevice(@NotNull HDC dc, int x, int y, int width, int height, int sx, int sy,
                int first, int lines, int @NotNull [] pixels, @NotNull Pointer header, int mode);
    }

    /** Transfers the top-down RGB buffer rendered by the status screen to the Windows client area. */
    static void blit(@NotNull HDC dc, @NotNull BufferedImage image) {
        try (var header = new Memory(40)) {
            header.clear();
            header.setInt(0, 40); // BITMAPINFOHEADER, top-down 32-bit RGB
            header.setInt(4, image.getWidth());
            header.setInt(8, -image.getHeight());
            header.setShort(12, (short) 1);
            header.setShort(14, (short) 32);
            int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
            Graphics.GDI.SetDIBitsToDevice(dc, 0, 0, image.getWidth(), image.getHeight(),
                    0, 0, 0, image.getHeight(), pixels, header, 0);
        }
    }
}
