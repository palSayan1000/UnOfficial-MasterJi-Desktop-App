package dev.masterji.desktop.ui;

import dev.masterji.desktop.session.DesktopSession;
import org.junit.jupiter.api.Test;

import static dev.masterji.desktop.ui.StatusScreen.Action.*;
import static dev.masterji.desktop.session.DesktopSession.State.*;
import static org.junit.jupiter.api.Assertions.*;

/** Tests recovery controls against their rendered geometry without opening a native window. */
class StatusScreenTest {
    /** Exercises hit testing after a resize or a change in display scaling. */
    @Test
    void actionAreasTrackScaleAndWindowSize() {
        var screen = new StatusScreen();
        for (var error : new DesktopSession.State[] { NETWORK_ERROR, ENGINE_ERROR }) {
            screen.show(error);
            screen.render(900, 600, 96);
            assertEquals(RETRY, screen.hit(360, 370));
            assertEquals(BROWSER, screen.hit(525, 370));
            screen.render(1800, 1200, 192);
            assertEquals(RETRY, screen.hit(720, 740));
            assertEquals(BROWSER, screen.hit(1050, 740));
            assertNull(screen.hit(360, 370));
        }
    }

    /** Prevents stale button bounds from reacting while the screen is inactive. */
    @Test
    void onlyErrorScreensAcceptRecoveryActions() {
        var screen = new StatusScreen();
        screen.show(NETWORK_ERROR);
        screen.render(900, 600, 96);
        assertEquals(RETRY, screen.focus());
        screen.toggleFocus();
        assertEquals(BROWSER, screen.focus());
        for (var state : new DesktopSession.State[] { STARTING, CONNECTING, ONLINE }) {
            screen.show(state);
            assertNull(screen.hit(360, 370));
            assertFalse(screen.error());
        }
    }

    /** Checks the initial keyboard action after moving between recovery states. */
    @Test
    void keyboardFocusWrapsAndResetsWhenAnotherErrorAppears() {
        var screen = new StatusScreen();
        screen.show(NETWORK_ERROR);
        screen.toggleFocus();
        screen.toggleFocus();
        assertEquals(RETRY, screen.focus());
        screen.toggleFocus();
        screen.show(ENGINE_ERROR);
        assertEquals(RETRY, screen.focus());
    }

    /** Checks both button targets when horizontal space is limited. */
    @Test
    void smallWindowsKeepBothActionsReachableAndSeparated() {
        var screen = new StatusScreen();
        screen.show(ENGINE_ERROR);
        screen.render(320, 200, 192);
        assertEquals(RETRY, screen.hit(100, 145));
        assertNull(screen.hit(148, 145));
        assertEquals(BROWSER, screen.hit(210, 145));
        assertNull(screen.hit(319, 199));
    }
}
