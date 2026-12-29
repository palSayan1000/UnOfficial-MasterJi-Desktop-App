package dev.masterji.desktop.windows;

import org.jetbrains.annotations.NotNull;

import java.util.Arrays;

/** Selects the interactive client or one of the isolated startup checks. */
enum LaunchMode {
    /** Uses the persistent profile and enables the user's notification and update settings. */
    RUN,

    /** Exercises native painting and cleanup without creating a browser. */
    WINDOW_TEST,

    /** Loads an offline test document in a separate WebView2 profile. */
    RENDER_TEST;

    /** Gives the window-only check precedence so it cannot accidentally start a browser. */
    static @NotNull LaunchMode fromArgs(@NotNull String @NotNull ... args) {
        var options = Arrays.asList(args);
        if (options.contains("--check-window")) {
            return WINDOW_TEST;
        }
        if (options.contains("--check")) {
            return RENDER_TEST;
        }
        return RUN;
    }
}
