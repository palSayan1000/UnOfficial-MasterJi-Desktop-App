package dev.masterji.desktop.webview;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.RECT;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import static dev.masterji.desktop.webview.Com.call;
import static dev.masterji.desktop.webview.Com.check;

/** Uses the original, immutable WebView2 Win32 interfaces (WebView2.h). */
public final class WebView implements AutoCloseable {
    /** Entry point exported by the x64 Microsoft WebView2 loader. */
    @SuppressWarnings("java:S100") // Bind the name exported by WebView2Loader.dll.
    interface Loader extends StdCallLibrary {
        /** Requests an environment for the supplied profile. Null options select runtime defaults. */
        int CreateCoreWebView2EnvironmentWithOptions(@Nullable WString executableFolder,
                @NotNull WString profile, @Nullable Pointer options, @NotNull Pointer callback);
    }

    // COM vtable slots include the three IUnknown methods.
    /** Retains a borrowed COM interface. */
    private static final int ADD_REF = 1;

    /** Releases an owned COM reference. */
    private static final int RELEASE = 2;

    /** Creates a controller in the selected environment. */
    private static final int CREATE_CONTROLLER = 3;

    /** Changes controller visibility. */
    private static final int SET_VISIBLE = 4;

    /** Updates the client bounds. */
    private static final int SET_BOUNDS = 6;

    /** Transfers keyboard focus to the page. */
    private static final int MOVE_FOCUS = 12;

    /** Notifies the controller about a parent window move. */
    private static final int POSITION_CHANGED = 23;

    /** Closes the controller before releasing it. */
    private static final int CLOSE = 24;

    /** Obtains the browser interface owned by the controller. */
    private static final int GET_WEBVIEW = 25;

    /** Reads the current page URL for origin checks. */
    private static final int GET_SOURCE = 4;

    /** Loads a URL in the current profile. */
    private static final int NAVIGATE = 5;

    /** Loads inline HTML for the renderer diagnostic. */
    private static final int NAVIGATE_TO_STRING = 6;

    /** Registers the navigation policy callback. */
    private static final int NAVIGATION_STARTING = 7;

    /** Registers the page completion callback. */
    private static final int NAVIGATION_COMPLETED = 15;

    /** Registers the process failure callback. */
    private static final int PROCESS_FAILED = 25;

    /** Runs a script on an approved origin. */
    private static final int EXECUTE_SCRIPT = 29;

    /** Registers the page message listener. */
    private static final int WEB_MESSAGE_RECEIVED = 34;

    /** Registers the popup policy callback. */
    private static final int NEW_WINDOW_REQUESTED = 44;

    /** Keeps Java handlers reachable while the controller holds native pointers. */
    private final List<Com.Handler> callbacks = new ArrayList<>();

    /** Windows handle hosting the browser surface. */
    private final HWND parent;

    /** Session adapter receiving browser events on the UI thread. */
    private final BrowserEvents events;

    /** Bound entry point for the selected WebView2 loader DLL. */
    private final Loader loader;

    /** Retained native controller until close releases it. */
    private @Nullable Pointer controller;

    /** Browser interface available after controller initialization. */
    private @Nullable Pointer browser;

    /** Prevents late callbacks from reaching a disposed window. */
    private boolean closed;

    /** Binds this window and event target to a specific WebView2 loader DLL. */
    public WebView(@NotNull HWND parent, @NotNull BrowserEvents events, @NotNull Path dll) {
        this.parent = new HWND(parent.getPointer());
        this.events = events;
        loader = Native.load(dll.toString(), Loader.class);
    }

    /** Retains a callback for the controller lifetime and suppresses events after shutdown. */
    private @NotNull Pointer handler(@NotNull String id, Com.@NotNull Action action) {
        var callback = new Com.Handler(id, (first, second) -> {
            if (!closed) action.run(first, second);
        }, events::fail);
        callbacks.add(callback);
        return callback.address;
    }

    /** Asynchronously creates the environment and controller using the selected profile directory. */
    public void start(@NotNull Path profile) {
        Pointer onEnvironment = handler("4E8A3389-C9D8-4BD2-B6B5-124FEE6CC14D", (hr, environment) -> {
            check("Create WebView2 environment", (int) hr);
            Pointer ready = handler("6C4819F3-C9B7-4260-8127-C9F5BDE7F68C", this::ready);
            check("Create controller", call(Objects.requireNonNull(environment, "WebView2 environment"),
                    CREATE_CONTROLLER, parent, ready));
        });
        check("Start WebView2", loader.CreateCoreWebView2EnvironmentWithOptions(
                null, new WString(profile.toString()), null, onEnvironment));
    }

    /** Retains the borrowed controller and installs event listeners before notifying the host. */
    private void ready(long hr, @Nullable Pointer newController) {
        check("Initialize WebView2", (int) hr);
        if (newController == null) {
            throw new IllegalStateException("WebView2 reported success without a controller");
        }

        controller = newController;
        call(controller, ADD_REF);
        var result = new PointerByReference();
        check("Get WebView2", call(controller, GET_WEBVIEW, result));
        browser = Objects.requireNonNull(result.getValue(), "WebView2 browser");

        subscribe(NAVIGATION_STARTING, "9ADBE429-F36D-432B-9DDC-F8881FBD76E3", this::onNavigationStarting);
        subscribe(NEW_WINDOW_REQUESTED, "D4C185FE-C81C-4989-97AF-2D3FA7AB5651", this::onNewWindow);
        subscribe(WEB_MESSAGE_RECEIVED, "57213F19-00E6-49FA-8E07-898EA01ECBD2", this::onWebMessage);
        subscribe(NAVIGATION_COMPLETED, "D33A35BF-1C49-4F98-93AB-006E0533FE1C", this::onNavigationCompleted);
        subscribe(PROCESS_FAILED, "79E0AEA4-990B-42D9-AA1D-0FCC2E5BC7F1", this::onProcessFailed);

        resize();
        visible(false);
        events.ready();
    }

    /** Distinguishes a trusted click from programmatic navigation and redirects. */
    private void onNavigationStarting(@NotNull Pointer args) {
        String url = Com.readString(args, 3); // get_Uri
        var click = new IntByReference();
        var redirect = new IntByReference();
        check("Read navigation gesture", call(args, 4, click));
        check("Read redirect flag", call(args, 5, redirect));
        boolean directClick = click.getValue() != 0 && redirect.getValue() == 0
                && DesktopPage.trusted(Com.readString(activeBrowser(), GET_SOURCE));
        if (events.cancelNavigation(url, directClick, false)) {
            check("Cancel navigation", call(args, 8, 1)); // put_Cancel
        }
    }

    /** Handles new tabs and popups before a browser window is created. */
    private void onNewWindow(@NotNull Pointer args) {
        var click = new IntByReference();
        check("Read popup gesture", call(args, 8, click));
        boolean directClick = click.getValue() != 0 && DesktopPage.trusted(Com.readString(activeBrowser(), GET_SOURCE));
        if (events.cancelNavigation(Com.readString(args, 3), directClick, true)) {
            check("Consume popup", call(args, 6, 1)); // put_Handled
        }
    }

    /** Forwards short event names from a trusted origin and releases the COM string. */
    private void onWebMessage(@NotNull Pointer args) {
        if (!DesktopPage.trusted(Com.readString(args, 3))) return;
        var value = new PointerByReference();
        // Web pages can also post arbitrary objects. Ignore non-string messages.
        if (call(args, 5, value) < 0 || value.getValue() == null) return;
        try {
            String message = value.getValue().getWideString(0);
            if (message.startsWith("mj:") && message.length() <= 20) events.activity(message);
        } finally {
            com.sun.jna.platform.win32.Ole32.INSTANCE.CoTaskMemFree(value.getValue());
        }
    }

    /** Installs page integration after successful navigation and reports the outcome. */
    private void onNavigationCompleted(@NotNull Pointer args) {
        var ok = new IntByReference();
        check("Read navigation status", call(args, 3, ok));
        var status = new IntByReference();
        if (ok.getValue() == 0) check("Read network error", call(args, 4, status));
        if (ok.getValue() != 0) executeOnMasterJi(DesktopPage.SCRIPT);
        events.loaded(ok.getValue() != 0, status.getValue());
    }

    /** Requests recovery when the browser or its main renderer stops. */
    private void onProcessFailed(@NotNull Pointer args) {
        var kind = new IntByReference();
        check("Read WebView2 failure", call(args, 3, kind));
        // A browser exit or main renderer crash requires a fresh controller.
        if (kind.getValue() <= 1) events.fail(new IllegalStateException("WebView2 stopped"));
    }

    /** Requires an active browser when a host command depends on a completed startup. */
    private @NotNull Pointer activeBrowser() {
        if (browser == null) throw new IllegalStateException("WebView2 is not ready");
        return browser;
    }

    /** Validates the borrowed event arguments before handing them to a synchronous listener. */
    private void subscribe(int slot, @NotNull String id, @NotNull Consumer<@NotNull Pointer> listener) {
        Pointer callback = handler(id, (_, args) ->
                listener.accept(Objects.requireNonNull(args, "WebView2 event arguments")));
        check("Subscribe to WebView2 event", call(activeBrowser(), slot, callback, new LongByReference()));
    }

    /** Checks the current origin before submitting a script. Success only means the request was accepted. */
    private boolean executeOnMasterJi(@NotNull String script) {
        if (browser == null || !DesktopPage.trusted(Com.readString(browser, GET_SOURCE))) return false;
        return call(browser, EXECUTE_SCRIPT, new WString(script), null) >= 0;
    }

    /** Asks the loaded page to open the Spaces directory without joining a room. */
    public boolean openSpaces() {
        return executeOnMasterJi(DesktopPage.SPACES);
    }

    /** Loads a destination selected by the desktop session. */
    public void navigate(@NotNull String url) {
        check("Navigate", call(activeBrowser(), NAVIGATE, new WString(url)));
    }

    /** Loads the isolated diagnostic document without contacting MasterJi. */
    public void html(@NotNull String document) {
        check("Display page", call(activeBrowser(), NAVIGATE_TO_STRING, new WString(document)));
    }

    /** Fits the browser to the nonempty client rectangle, skipping minimized windows. */
    public void resize() {
        if (controller == null) return;
        var bounds = new RECT();
        User32.INSTANCE.GetClientRect(parent, bounds);
        if (bounds.right > 0 && bounds.bottom > 0) {
            // A 16-byte RECT passed by value is an indirect argument on the Microsoft x64 ABI.
            check("Resize WebView2", call(controller, SET_BOUNDS, bounds));
        }
    }

    /** Notifies WebView2 so popups follow their parent window. */
    public void moved() {
        if (controller != null) call(controller, POSITION_CHANGED);
    }

    /** Shows or hides the embedded controller while retaining its page. */
    public void visible(boolean visible) {
        if (controller != null) check("Set visibility", call(controller, SET_VISIBLE, visible ? 1 : 0));
    }

    /** Transfers keyboard focus to the browser after activation. */
    public void focus() {
        if (controller != null) call(controller, MOVE_FOCUS, 0);
    }

    /** Stops event delivery, closes the controller and releases each owned COM pointer once. */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (controller != null) call(controller, CLOSE);
        if (browser != null) call(browser, RELEASE);
        if (controller != null) call(controller, RELEASE);
        controller = null;
        browser = null;
        callbacks.clear();
    }
}
