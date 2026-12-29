package dev.masterji.desktop.webview;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Checks the page integration boundary independently of the navigation policy. */
class DesktopPageTest {
    /** Restricts script access to the two approved web origins, including during sign-in. */
    @Test
    void onlyMasterJiWebOriginsCanUseTheDesktopBridge() {
        assertTrue(DesktopPage.trusted("https://www.masterji.co/login"));
        assertTrue(DesktopPage.trusted("https://masterji.co:443/dashboard"));
        for (var url : new String[]{"http://masterji.co", "https://www.masterji.co:8443/",
                "https://user@masterji.co", "https://masterji.co.example.com", "https://other.masterji.co",
                "https://accounts.google.com", "https://github.com/login", "about:blank", "bad URI"}) {
            assertFalse(DesktopPage.trusted(url), url);
        }
    }

    /** Checks resources through the class loader used by the integration layer. */
    @Test
    void bothScriptsAreAvailableFromTheRuntimeClasspath() {
        assertFalse(DesktopPage.SCRIPT.isBlank());
        assertFalse(DesktopPage.SPACES.isBlank());
    }
}
