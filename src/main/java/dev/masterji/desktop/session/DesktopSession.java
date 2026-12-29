package dev.masterji.desktop.session;

import dev.masterji.desktop.navigation.Navigation;
import org.jetbrains.annotations.NotNull;

import java.net.URI;
import java.util.Objects;

/** Navigation and recovery decisions. Called on the UI thread, independent of Win32. */
public final class DesktopSession {
    /** Tracks browser startup, navigation, successful loading and the two recovery paths. */
    public enum State {
        /** Waiting for the browser controller. */
        STARTING,

        /** Waiting for the dashboard navigation to complete. */
        CONNECTING,

        /** The controller can be reused for a page retry. */
        NETWORK_ERROR,

        /** Retrying requires a new browser controller. */
        ENGINE_ERROR,

        /** The page is visible and can send desktop events. */
        ONLINE;

        /** Whether the local screen should offer recovery actions. */
        public boolean isError() {
            return this == ENGINE_ERROR || this == NETWORK_ERROR;
        }
    }

    /** Operations supplied by the Windows host or a test double. All calls run on the UI thread. */
    public interface View {
        /** Shows the local screen or the live page for the supplied state. */
        void display(@NotNull State state);

        /** Updates the window caption without displaying URL parameters. */
        void title(@NotNull String text);

        /** Creates a browser controller and reports readiness asynchronously. */
        void startEngine();

        /** Requests navigation in the existing browser profile. */
        void navigate(@NotNull URI destination);

        /** Hands a validated destination to the system browser. */
        void openExternal(@NotNull URI destination);
    }

    /** Validated destination for startup, retries and browser fallback. */
    private final URI dashboard;

    /** Host responsible for visual changes and platform operations. */
    private final View view;

    /** Current navigation phase used to reject stale callbacks. */
    private State state = State.STARTING;

    /** Validates the dashboard origin before allowing the view to start. */
    public DesktopSession(@NotNull URI dashboard, @NotNull View view) {
        if (Navigation.classify(dashboard.toString()) != Navigation.Target.APP) {
            throw new IllegalArgumentException("Invalid MasterJi dashboard URL");
        }
        this.dashboard = dashboard;
        this.view = Objects.requireNonNull(view);
    }

    /** Returns the current state, including any pending connection attempt. */
    public @NotNull State state() {
        return state;
    }

    /** Enters startup before asking the host to create the browser. */
    public void start() {
        transition(State.STARTING);
        view.startEngine();
    }

    /** Starts the first navigation once, ignoring stale readiness callbacks. */
    public void engineReady() {
        if (state == State.STARTING) connect();
    }

    /** Requires a new controller on the next retry. */
    public void engineFailed() {
        transition(State.ENGINE_ERROR);
    }

    /** Reuses a working controller, restarts a failed one and ignores duplicate requests. */
    public void returnHome() {
        switch (state) {
            case ENGINE_ERROR -> start();
            case NETWORK_ERROR, ONLINE -> connect();
            case STARTING, CONNECTING -> { /* already in progress */ }
        }
    }

    /** Opens the configured dashboard without forwarding the current session URL. */
    public void openInBrowser() {
        view.openExternal(dashboard);
    }

    /** True delegates to WebView2. False consumes the request, including browser hand-offs. */
    public boolean allowNavigation(@NotNull String url, boolean userClick, boolean popup) {
        if (url.equals("about:blank")) return true;
        return switch (Navigation.classify(url)) {
            case APP -> {
                if (!popup) view.title("MasterJi");
                yield true;
            }
            case EXTERNAL -> {
                URI uri = URI.create(url);
                if (!Navigation.isSignIn(uri)) {
                    if (userClick) {
                        view.openExternal(uri);
                        yield false;
                    }
                    if (popup) yield false;
                }
                if (!popup) view.title(uri.getHost() + "  —  MasterJi");
                yield true;
            }
            case BLOCKED -> false;
        };
    }

    /** Accepts page completion only while connecting or online, so late events cannot dismiss an error. */
    public void loaded(boolean success) {
        if (state == State.CONNECTING || state == State.ONLINE) {
            transition(success ? State.ONLINE : State.NETWORK_ERROR);
        }
    }

    /** Shows the loading state before requesting the dashboard. */
    private void connect() {
        transition(State.CONNECTING);
        view.navigate(dashboard);
    }

    /** Updates the model before notifying the view, which may call back synchronously. */
    private void transition(@NotNull State next) {
        state = next;
        view.display(next);
    }
}
