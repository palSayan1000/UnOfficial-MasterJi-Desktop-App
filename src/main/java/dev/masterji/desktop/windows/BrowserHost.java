package dev.masterji.desktop.windows;

import com.sun.jna.WString;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinUser;
import dev.masterji.desktop.config.DesktopConfig;
import dev.masterji.desktop.session.DesktopSession;
import dev.masterji.desktop.webview.BrowserEvents;
import dev.masterji.desktop.webview.WebView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

import static dev.masterji.desktop.session.DesktopSession.State.NETWORK_ERROR;
import static dev.masterji.desktop.session.DesktopSession.State.ONLINE;
import static dev.masterji.desktop.session.DesktopSession.State.STARTING;
import static dev.masterji.desktop.windows.WindowApi.API;

/** Adapts a single WebView2 controller to the desktop session on the UI thread. */
final class BrowserHost implements DesktopSession.View, BrowserEvents, AutoCloseable {
    /** Defers recovery until the native callback returns. */
    static final int WM_APP_ERROR = 0x8001;

    /** Queues a single dashboard retry. */
    static final int WM_RETRY = 0x8002;

    /** Timer used until WebView2 is ready or the offline renderer check is complete. */
    static final int STARTUP_TIMER = 1;

    /** Records failures that cross the native window boundary. */
    private static final System.Logger LOG = System.getLogger(BrowserHost.class.getName());

    /** User32 entry points shared by windows on this thread. */
    private static final User32 USER = User32.INSTANCE;

    /** WebView2 operation-cancelled status for intentional navigation handoffs. */
    private static final int CANCELLED = 14;

    /** Parent window, owned by NativeWindow for the lifetime of this controller. */
    private final HWND hwnd;

    /** Owns navigation and recovery decisions on the UI thread. */
    private final DesktopSession session;

    /** Interactive launch or one of the offline diagnostics. */
    private final LaunchMode mode;

    /** WebView2 data directory selected for this launch. */
    private final Path profile;

    /** Browser startup watchdog interval in milliseconds. */
    private final int timeout;

    /** Current browser controller, absent before startup and during recovery. */
    private @Nullable WebView view;

    /** First failure in the current startup attempt. */
    private @Nullable Throwable failure;

    /** Set when the requested diagnostic reaches its success condition. */
    private boolean passed;

    /** Defers external links and handles activity codes from an online page. */
    private final PageActions actions;

    /** Local presentation used during startup and after failures. */
    private final RecoveryScreen recovery;

    /** Connects recovery actions and validates the watchdog before starting any browser work. */
    BrowserHost(@NotNull HWND hwnd, @NotNull DesktopConfig config, @NotNull LaunchMode mode,
                @NotNull Path profile, @NotNull Consumer<String> alerts) {
        this.hwnd = hwnd;
        this.mode = mode;
        this.profile = profile;
        actions = new PageActions(hwnd, alerts);
        session = new DesktopSession(config.dashboard(), this);
        recovery = new RecoveryScreen(hwnd, this::requestHome, session::openInBrowser);
        timeout = Math.toIntExact(config.startupTimeout().toMillis());
        if (timeout < 1) {
            throw new IllegalArgumentException("Startup timeout must be positive");
        }
    }

    /** Starts the session or exercises only the local recovery view during a window check. */
    void startContent() {
        if (mode == LaunchMode.WINDOW_TEST) {
            USER.MoveWindow(hwnd, 0, 0, 900, 600, false);
            display(NETWORK_ERROR);
            recovery.paint();
            completeCheck();
            return;
        }
        session.start();
    }

    /** Records success before posting the asynchronous close request. */
    private void completeCheck() {
        passed = true;
        USER.PostMessage(hwnd, WinUser.WM_CLOSE, null, null);
    }

    /** Reports a diagnostic failure after leaving the native message loop. */
    void verifyDiagnostic() {
        if (mode != LaunchMode.RUN && (!passed || failure != null)) {
            throw new IllegalStateException("Desktop check failed", failure);
        }
    }

    /** Starts WebView2 with the current profile and arms the startup watchdog. */
    @Override
    public void startEngine() {
        try {
            failure = null;
            Files.createDirectories(profile);
            var dll = WindowsRuntime.loader().orElseThrow(() -> new IllegalStateException("WebView2Loader.dll missing"));
            view = new WebView(hwnd, this, dll);
            if (API.SetTimer(hwnd, STARTUP_TIMER, timeout, null) == 0) {
                throw new IllegalStateException("Could not start the WebView2 watchdog");
            }
            view.start(profile);
        } catch (Exception | LinkageError error) {
            fail(error);
        }
    }

    /** Gives the recovery controls or the browser ownership of the client area. */
    @Override
    public void display(DesktopSession.@NotNull State state) {
        if (view != null) {
            view.visible(state == ONLINE);
        }
        if (state != ONLINE) {
            title(NativeWindow.TITLE);
        } else if (hwnd.equals(USER.GetForegroundWindow())) {
            focusBrowser();
        }
        recovery.show(state);
    }

    /** Routes native paint and input messages to the local status controls. */
    @NotNull RecoveryScreen recovery() {
        return recovery;
    }

    /** Routes deferred shell requests to this session's page actions. */
    @NotNull PageActions actions() {
        return actions;
    }

    /** Keeps browser popups aligned with the parent window. */
    void onMove() {
        if (view != null) {
            view.moved();
        }
    }

    /** Synchronizes the active surface with the parent's new client area. */
    void onResize() {
        if (view != null) {
            view.resize();
        }
        recovery.invalidate();
    }

    /** Keeps keyboard focus on the recovery controls until a page is available. */
    void focusBrowser() {
        if (view != null && session.state() == ONLINE) {
            view.focus();
        }
    }

    /** Defers navigation until the calling native input handler has finished. */
    void requestHome() {
        USER.PostMessage(hwnd, WM_RETRY, null, null);
    }

    /** Restarts the current session or returns to its dashboard. */
    void returnHome() {
        session.returnHome();
    }

    /** Requests the dashboard in the user's default browser. */
    void openInBrowser() {
        session.openInBrowser();
    }

    /** Sets the Unicode window caption. */
    @Override
    public void title(@NotNull String text) {
        API.SetWindowTextW(hwnd, new WString(text));
    }

    /** Passes a validated URI to the active browser controller. */
    @Override
    public void navigate(@NotNull URI destination) {
        if (view == null) {
            throw new IllegalStateException("Cannot navigate without a browser");
        }
        view.navigate(destination.toASCIIString());
    }

    /** Queues one browser hand-off to avoid running the shell inside a WebView2 callback. */
    @Override
    public void openExternal(@NotNull URI destination) {
        if (mode == LaunchMode.RUN) {
            actions.openExternal(destination);
        }
    }

    /** Requests the directory only on a connected page. */
    void openSpaces() {
        if (session.state() != ONLINE || view == null) {
            WindowApi.info(hwnd, "Sign in to MasterJi first to open your cohort’s voice Spaces.");
            return;
        }
        actions.requestSpaces(view::openSpaces);
    }

    /** Allows only interactive, online sessions to send events to the desktop. */
    @Override
    public void activity(@NotNull String message) {
        if (mode == LaunchMode.RUN && session.state() == ONLINE) {
            actions.activity(message);
        }
    }

    /** Loads the local check document or starts the normal dashboard connection. */
    @Override
    public void ready() {
        if (view == null) {
            return;
        }
        if (mode == LaunchMode.RENDER_TEST) {
            USER.MoveWindow(hwnd, 0, 0, 900, 600, false);
            view.html("<!doctype html><title>MasterJi desktop check</title><p>Ready</p>");
        } else {
            API.KillTimer(hwnd, STARTUP_TIMER);
            session.engineReady();
        }
    }

    /** Limits the renderer test to its inline document and delegates normal requests to the session. */
    @Override
    public boolean cancelNavigation(@NotNull String url, boolean userClick, boolean popup) {
        if (mode == LaunchMode.RENDER_TEST) {
            return !url.startsWith("data:text/html");
        }
        return !session.allowNavigation(url, userClick, popup);
    }

    /** Completes a renderer check or reports a page result, ignoring cancelled navigation. */
    @Override
    public void loaded(boolean success, int status) {
        if (mode == LaunchMode.RENDER_TEST) {
            if (!success) {
                fail(new IllegalStateException("Test navigation failed, status " + status));
                return;
            }
            completeCheck();
        } else if (success || status != CANCELLED) {
            session.loaded(success);
        }
    }

    /** Ignores an already queued timer tick after a successful interactive startup. */
    void onTimeout() {
        if (mode == LaunchMode.RENDER_TEST || session.state() == STARTING) {
            fail(new IllegalStateException("WebView2 startup timed out"));
        }
    }

    /** Retains the first error and schedules teardown outside the native callback. */
    @Override
    public void fail(@NotNull Throwable error) {
        if (failure != null) {
            return;
        }
        failure = new IllegalStateException("Window operation failed", error);
        LOG.log(System.Logger.Level.ERROR, "Desktop window operation failed", error);
        USER.PostMessage(hwnd, WM_APP_ERROR, null, null);
    }

    /** Tears down a failed controller outside its callback so the user can retry. */
    void onBrowserError() {
        close();
        if (mode == LaunchMode.RUN) {
            session.engineFailed();
        } else {
            USER.PostMessage(hwnd, WinUser.WM_CLOSE, null, null);
        }
    }

    /** Stops the watchdog and releases any active browser controller. */
    @Override
    public void close() {
        API.KillTimer(hwnd, STARTUP_TIMER);
        if (view != null) {
            view.close();
            view = null;
        }
    }
}
