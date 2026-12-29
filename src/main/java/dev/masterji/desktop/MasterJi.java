package dev.masterji.desktop;

import dev.masterji.desktop.config.DesktopConfig;
import dev.masterji.desktop.windows.WindowsRuntime;
import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.annotations.QuarkusMain;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jetbrains.annotations.NotNull;

/** Quarkus entry point. Delegates desktop lifecycle and diagnostics to {@link WindowsRuntime}. */
@QuarkusMain
public class MasterJi implements QuarkusApplication {
    /** Validated desktop settings supplied by Quarkus at startup. */
    private final DesktopConfig config;

    /** Build version used for release comparisons and diagnostic output. */
    private final String version;

    /** Binds the application to the same version used for packaging. */
    @Inject
    public MasterJi(@NotNull DesktopConfig config,
                    @ConfigProperty(name = "quarkus.application.version") @NotNull String version) {
        this.config = config;
        this.version = version;
    }

    /** Runs the selected mode until its window closes and returns the process exit code. */
    @Override
    public int run(@NotNull String @NotNull ... args) {
        return WindowsRuntime.launch(config, version, args);
    }
}
