package dev.masterji.desktop.session;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static dev.masterji.desktop.session.DesktopSession.State.*;
import static org.junit.jupiter.api.Assertions.*;

/** Drives the session with a recording view so each browser callback can be delivered independently. */
class DesktopSessionTest {
    /** Trusted dashboard used by the recording view. */
    private static final URI HOME = URI.create("https://www.masterji.co/dashboard");

    /** Captures host operations without native windows. */
    private final FakeView view = new FakeView();

    /** Fresh session for each callback sequence. */
    private final DesktopSession session = new DesktopSession(HOME, view);

    /** Simulates two rapid retry clicks after the page fails to load. */
    @Test
    void networkRetryReusesTheBrowserAndIgnoresDuplicateClicks() {
        session.start();
        session.engineReady();
        session.loaded(false);
        assertEquals(NETWORK_ERROR, view.state);
        session.returnHome();
        session.returnHome();
        assertEquals(CONNECTING, view.state);
        assertEquals(2, view.requests);
        assertEquals(1, view.starts);
        session.loaded(true);
        assertEquals(ONLINE, view.state);
    }

    /** Replays callbacks from a failed controller before requesting a replacement. */
    @Test
    void engineFailureRequiresRestartAndIgnoresLateEvents() {
        session.start();
        session.engineFailed();
        session.loaded(true);
        session.engineReady();
        assertEquals(ENGINE_ERROR, view.state);
        session.returnHome();
        assertEquals(2, view.starts);
        assertEquals(STARTING, view.state);
        session.engineReady();
        assertEquals(1, view.requests);
    }

    /** Checks that a transient login code never reaches the default browser. */
    @Test
    void browserFallbackUsesOnlyTheConfiguredDashboard() {
        assertTrue(session.allowNavigation("https://login.example.org/?code=example", false, false));
        assertEquals("login.example.org  —  MasterJi", view.title);
        session.openInBrowser();
        assertEquals(HOME, view.external);
        assertFalse(session.allowNavigation("file:///example", false, false));
    }

    /** Requires a trusted starting point even when configuration is supplied externally. */
    @Test
    void rejectsNonMasterJiStartupUrls() {
        /** Most recent system browser destination. */
        URI external = URI.create("https://example.org");
        assertThrows(IllegalArgumentException.class, () -> new DesktopSession(external, view));
    }

    /** Reorders startup events to catch multiple requests for the initial dashboard. */
    @Test
    void ignoresPrematureLoadEventsAndDuplicateReadyCallbacks() {
        session.start();
        session.returnHome();
        session.loaded(true);
        assertEquals(STARTING, session.state());
        assertEquals(0, view.requests);
        session.engineReady();
        session.engineReady();
        assertEquals(CONNECTING, session.state());
        assertEquals(1, view.requests);
    }

    /** Checks the difference between returning home and replacing the controller. */
    @Test
    void returningHomeFromAnOnlinePageUsesTheExistingEngine() {
        session.start();
        session.engineReady();
        session.loaded(true);
        session.returnHome();
        assertEquals(CONNECTING, view.state);
        assertEquals(2, view.requests);
        assertEquals(1, view.starts);
    }

    /** Simulates a stale completion arriving while the retry screen is visible. */
    @Test
    void lateSuccessCannotDismissTheNetworkErrorWithoutARetry() {
        session.start();
        session.engineReady();
        session.loaded(true);
        session.loaded(false);
        session.loaded(true);
        assertEquals(NETWORK_ERROR, view.state);
        assertEquals(1, view.requests);
    }

    /** Exercises the transition from an external host caption back to the application name. */
    @Test
    void returningFromAnExternalPageRestoresTheAppTitle() {
        assertTrue(session.allowNavigation("https://login.example.org/signin", false, false));
        String externalTitle = view.title;
        assertFalse(session.allowNavigation("javascript:void(0)", false, false));
        assertTrue(session.allowNavigation("about:blank", false, false));
        assertEquals(externalTitle, view.title);
        assertTrue(session.allowNavigation(HOME.toString(), false, false));
        assertEquals("MasterJi", view.title);
    }

    /** Covers both ordinary user navigation and links that request a new window. */
    @Test
    void clickedExternalLinksUseTheBrowserForBothTabsAndPopups() {
        for (String link : new String[]{"https://x.com/example", "https://www.linkedin.com/in/example/",
                "https://github.com/example", "https://leetcode.com/u/example", "https://example.com/blog?q=java"}) {
            for (boolean popup : new boolean[]{true, false}) {
                view.external = null;
                assertFalse(session.allowNavigation(link, true, popup));
                assertEquals(URI.create(link), view.external);
                assertNull(view.title);
            }
        }
    }

    /** Keeps authentication redirects with the profile that initiated sign-in. */
    @Test
    void internalLinksAndSignInStayInWebView() {
        for (String link : new String[]{"https://www.masterji.co/town-halls/a/b",
                "https://accounts.google.com/o/oauth2/auth", "https://github.com/login/oauth/authorize"}) {
            assertTrue(session.allowNavigation(link, true, true));
            assertTrue(session.allowNavigation(link, true, false));
        }
        assertNull(view.external);
    }

    /** Restricts desktop handoff to valid links opened by a user gesture. */
    @Test
    void popupsCannotLaunchExternalAppsWithoutAUserGestureOrWithUnsafeSchemes() {
        assertFalse(session.allowNavigation("https://example.org", false, true));
        for (String link : new String[]{"file:///test", "javascript:alert(1)", "custom:action",
                "https://masterji.co@evil.example/", "http://example.org"}) {
            assertFalse(session.allowNavigation(link, true, true));
            assertFalse(session.allowNavigation(link, true, false));
        }
        assertNull(view.external);
    }

    /** Records each view operation without starting Windows or a browser. */
    private static final class FakeView implements DesktopSession.View {
        /** Number of controller creation requests. */
        int starts;

        /** Number of dashboard navigation requests. */
        int requests;

        /** Last state rendered by the host. */
        DesktopSession.@Nullable State state;
        @Nullable URI external;

        /** Last requested window caption. */
        @Nullable String title;

        @Override
        public void display(DesktopSession.@NotNull State next) { state = next; }

        @Override
        public void title(@NotNull String text) { title = text; }

        @Override
        public void startEngine() { starts++; }

        @Override
        public void navigate(@NotNull URI destination) {
            assertEquals(HOME, destination);
            requests++;
        }

        @Override
        public void openExternal(@NotNull URI destination) { external = destination; }
    }
}
