package dev.masterji.desktop.config;

import io.smallrye.config.ConfigMapping;
import org.jetbrains.annotations.NotNull;

import java.net.URI;
import java.time.Duration;

/** Typed settings from the {@code masterji} section of {@code application.yml}. */
@ConfigMapping(prefix = "masterji")
public interface DesktopConfig {
    /** Initial HTTPS page and destination of the dashboard and browser commands. */
    @NotNull URI dashboard();

    /** Maximum wait for the WebView2 controller to initialize. */
    @NotNull Duration startupTimeout();

    /** Public GitHub owner and repository used to check for desktop releases. */
    @NotNull String updateRepository();

    /** Enables background checks. Manual checks remain available from the window menu. */
    boolean automaticUpdates();
}
