package dev.masterji.desktop.navigation;

import org.junit.jupiter.api.Test;

import java.net.URI;

import static dev.masterji.desktop.navigation.Navigation.Target.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers the URL classification used before any desktop navigation. */
class NavigationTest {
    /** Separates exact hosts and subdomains from deceptive suffixes and unrelated identity providers. */
    @Test
    void acceptsOnlyMasterJiOriginsAsTheApp() {
        assertEquals(APP, Navigation.classify("https://www.masterji.co/dashboard"));
        assertEquals(APP, Navigation.classify("https://MASTERJI.co:443/"));
        assertEquals(EXTERNAL, Navigation.classify("https://masterji.co.example.org/login"));
        assertEquals(EXTERNAL, Navigation.classify("https://notmasterji.co"));
        assertEquals(EXTERNAL, Navigation.classify("https://accounts.google.com"));
    }

    /** Rejects non-HTTPS schemes, ambiguous authorities and malformed links before they reach the shell. */
    @Test
    void blocksUnsafeNavigations() {
        for (String url : new String[]{"http://www.masterji.co", "javascript:alert(1)", "file:///C:/test",
                "https://masterji.co@other.test", "https://masterji.co:8888", "data:text/html,test", "%%%bad"}) {
            assertEquals(BLOCKED, Navigation.classify(url), url);
        }
    }

    /** Keeps GitHub profiles external and handles URIs with no host without throwing. */
    @Test
    void distinguishesLoginRoutesFromProfilesAndRelativePaths() {
        assertTrue(Navigation.isSignIn(URI.create("https://github.com/login/oauth/authorize")));
        assertFalse(Navigation.isSignIn(URI.create("https://github.com/login-tools")));
        assertFalse(Navigation.isSignIn(URI.create("/login")));
        assertFalse(Navigation.isSignIn(URI.create("about:blank")));
    }
}
