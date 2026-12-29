package dev.masterji.desktop.windows;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Tests launch mode selection before any native resources are created. */
class LaunchModeTest {
    /** Preserves interactive startup in the absence of a diagnostic request. */
    @Test
    void normalLaunchDoesNotSelectADiagnosticMode() {
        assertEquals(LaunchMode.RUN, LaunchMode.fromArgs());
        assertEquals(LaunchMode.RUN, LaunchMode.fromArgs("--check-other"));
    }

    /** Distinguishes the page rendering check from a normal launch. */
    @Test
    void renderCheckRequiresAnExplicitFlag() {
        assertEquals(LaunchMode.RENDER_TEST, LaunchMode.fromArgs("--check"));
    }

    /** Keeps the window-only check usable without a functioning WebView2 runtime. */
    @Test
    void windowCheckNeverStartsTheRendererEvenWhenBothFlagsArePresent() {
        assertEquals(LaunchMode.WINDOW_TEST, LaunchMode.fromArgs("--check-window"));
        assertEquals(LaunchMode.WINDOW_TEST, LaunchMode.fromArgs("--check", "--check-window"));
    }
}
