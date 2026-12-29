package dev.masterji.desktop.webview;

import org.jetbrains.annotations.NotNull;

/** WebView callbacks run on the same Windows apartment as the host. */
public interface BrowserEvents {
    /** Signals that the controller can accept the first navigation. */
    void ready();

    /** Returns true to cancel a navigation or consume a popup. A user click excludes automatic redirects. */
    boolean cancelNavigation(@NotNull String url, boolean userClick, boolean popup);

    /** Reports completion with the WebView2 error code when loading fails. */
    void loaded(boolean success, int status);

    /** Delivers a short event identifier from a trusted top-level MasterJi page. */
    void activity(@NotNull String message);

    /** Defers browser failure handling to the host message loop. */
    void fail(@NotNull Throwable error);
}
