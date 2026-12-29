package dev.masterji.desktop.windows;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.COM.COMUtils;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.Win32Exception;
import com.sun.jna.platform.win32.WinDef.HICON;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.LRESULT;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.platform.win32.WinUser.MSG;
import com.sun.jna.platform.win32.WinUser.WNDCLASSEX;
import com.sun.jna.platform.win32.WinUser.WindowProc;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.Reference;

import static dev.masterji.desktop.windows.WindowApi.API;

/** Owns a Win32 window, its registered class and icons on one COM apartment thread. */
final class NativeWindow implements AutoCloseable {
    /** Caption restored after external sign-in. */
    static final String TITLE = "MasterJi";

    /** Stable name used to restore an existing interactive instance. */
    private static final String CLASS_NAME = "MasterJiDesktopWindow";

    /** User32 operations shared by window creation and the message loop. */
    private static final User32 USER = User32.INSTANCE;

    /** Keeps the JNA procedure and both icon handles reachable until the class is unregistered. */
    private final WNDCLASSEX registration = new WNDCLASSEX();

    /** Set only after this instance successfully registered the window class. */
    private boolean registered;

    /** Assigned after CreateWindowEx returns, before attaching the application handler. */
    private @Nullable HWND handle;

    /** Windows handles early creation messages and late teardown messages itself. */
    private @Nullable WindowProc listener;

    /** Initializes COM on the thread that will dispatch all browser callbacks. */
    NativeWindow() {
        API.SetThreadDpiAwarenessContext(Pointer.createConstant(-4)); // per monitor v2
        COMUtils.checkRC(Ole32.INSTANCE.CoInitializeEx(null, Ole32.COINIT_APARTMENTTHREADED));
    }

    /** Returns true after asking a running application to restore its existing browser profile. */
    static boolean restoreExisting() {
        HWND previous = USER.FindWindow(CLASS_NAME, null);
        if (previous == null) {
            return false;
        }

        USER.PostMessage(previous, TrayIcon.RESTORE, null, null);
        return true;
    }

    /** Registers the window and loads the small caption icon and the large application icon. */
    @NotNull HWND create(@NotNull LaunchMode mode) {
        registration.cbSize = registration.size();
        registration.lpfnWndProc = (WindowProc) this::dispatch;
        registration.hInstance = Kernel32.INSTANCE.GetModuleHandle(null);
        registration.lpszClassName = mode == LaunchMode.RUN ? CLASS_NAME : CLASS_NAME + "Test";
        registration.hCursor = API.LoadCursorW(null, Pointer.createConstant(32512));
        registration.hIcon = WindowsRuntime.icon(USER.GetSystemMetrics(WinUser.SM_CXICON));
        registration.hIconSm = WindowsRuntime.icon(USER.GetSystemMetrics(WinUser.SM_CXSMICON));

        if (mode == LaunchMode.WINDOW_TEST && (registration.hIcon == null || registration.hIconSm == null)) {
            throw new IllegalStateException("Unable to load the MasterJi window icons");
        }
        if (USER.RegisterClassEx(registration).intValue() == 0) {
            throw new Win32Exception(Native.getLastError());
        }
        registered = true;

        handle = USER.CreateWindowEx(0, registration.lpszClassName, TITLE,
                WinUser.WS_OVERLAPPEDWINDOW | WinUser.WS_CLIPCHILDREN,
                Integer.MIN_VALUE, 0, 1200, 760, null, null, registration.hInstance, null);
        if (handle == null) {
            throw new Win32Exception(Native.getLastError());
        }
        if (!TitleBar.apply(handle)) {
            System.getLogger(NativeWindow.class.getName()).log(System.Logger.Level.DEBUG,
                    "Using the default Windows caption colors");
        }
        return new HWND(handle.getPointer());
    }

    /** Borrows the registered application icon for the tray until this window closes. */
    @Nullable HICON icon() {
        return registration.hIcon;
    }

    /** Windows can call the procedure synchronously while creating or destroying the window. */
    private @NotNull LRESULT dispatch(@NotNull HWND hwnd, int message, @NotNull WPARAM w, @NotNull LPARAM l) {
        if (listener == null) {
            return USER.DefWindowProc(hwnd, message, w, l);
        }

        return listener.callback(hwnd, message, w, l);
    }

    /** Enables application callbacks only while all menu, update and browser resources are alive. */
    void run(@NotNull WindowProc procedure, @NotNull Runnable start) {
        listener = procedure;
        try {
            start.run();
            var message = new MSG();
            while (true) {
                int status = USER.GetMessage(message, null, 0, 0);
                if (status == 0) {
                    break;
                }
                if (status == -1) {
                    throw new Win32Exception(Native.getLastError());
                }

                USER.TranslateMessage(message);
                USER.DispatchMessage(message);
            }
        } finally {
            listener = null;
        }
    }

    /** Releases resources in ownership order even when registration or creation failed. */
    @Override
    public void close() {
        try {
            if (handle != null && USER.IsWindow(handle)) {
                USER.DestroyWindow(handle);
            }
            if (registered) {
                USER.UnregisterClass(registration.lpszClassName, registration.hInstance);
            }
            if (registration.hIconSm != null) {
                USER.DestroyIcon(registration.hIconSm);
            }
            if (registration.hIcon != null) {
                USER.DestroyIcon(registration.hIcon);
            }
        } finally {
            Ole32.INSTANCE.CoUninitialize();
            Reference.reachabilityFence(registration);
        }
    }
}
