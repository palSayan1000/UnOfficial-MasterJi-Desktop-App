package dev.masterji.desktop.windows;

import com.sun.jna.WString;
import com.sun.jna.platform.win32.WinDef.HICON;

import dev.masterji.desktop.config.DesktopConfig;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Stream;

/** Starts the Windows host and resolves per-user storage, icons and loader locations. */
public final class WindowsRuntime {
    /** Routes diagnostics through the same logging configuration as the rest of Quarkus. */
    private static final System.Logger LOG = System.getLogger(WindowsRuntime.class.getName());

    /** Selects the interactive app or a diagnostic mode and returns zero on successful exit. */
    public static int launch(@NotNull DesktopConfig config, @NotNull String version, @NotNull String @NotNull ... args) {
        var mode = LaunchMode.fromArgs(args);
        boolean check = mode != LaunchMode.RUN;
        try {
            if (!"amd64".equals(System.getProperty("os.arch")) || !System.getProperty("os.name").startsWith("Windows")) {
                throw new IllegalStateException("This build requires Windows x64.");
            }
            var profile = mode == LaunchMode.RENDER_TEST
                    ? diagnosticProfile() : profile();
            DesktopWindow.run(config, mode, version, profile);
            if (check) LOG.log(System.Logger.Level.INFO, "MasterJi {0} desktop check passed", version);
            return 0;
        } catch (Exception | LinkageError error) {
            LOG.log(System.Logger.Level.ERROR, "Desktop startup failed", error);
            if (!check) {
                Throwable cause = error.getCause() == null ? error : error.getCause();
                WindowApi.API.MessageBoxW(null, new WString(cause.toString()), new WString("MasterJi"), 0x10);
            }
            return 1;
        }
    }

    /** Isolates rendering diagnostics from the signed-in profile in the current user's app directory. */
    static @NotNull Path diagnosticProfile() throws IOException {
        Path root = Files.createDirectories(appDirectory().resolve("Diagnostics"));
        return Files.createTempDirectory(root, "render-");
    }

    /** Creates an owned icon at a system-selected pixel size. Returns null if Windows cannot decode the resource. */
    static @Nullable HICON icon(int size) {
        // Load the same logo when launched through IntelliJ, java.exe or jpackage.
        try (var stream = WindowsRuntime.class.getResourceAsStream("/windows/masterji.png")) {
            if (stream == null) throw new IllegalStateException("Missing MasterJi logo");
            byte[] png = stream.readAllBytes();
            return WindowApi.API.CreateIconFromResourceEx(png, png.length, true, 0x00030000, size, size, 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Keeps settings beneath the current Windows account, independent of executable location. */
    static @NotNull Path appDirectory() {
        return Path.of(System.getenv("LOCALAPPDATA")).resolve("MasterJi Desktop");
    }

    /** Returns the persistent WebView2 directory for the current Windows account. */
    static @NotNull Path profile() {
        return profile(Path.of(System.getenv("LOCALAPPDATA")));
    }

    /** Builds the version-independent profile path beneath the supplied local data directory. */
    static @NotNull Path profile(@NotNull Path localAppData) {
        return localAppData.resolve("MasterJi Desktop").resolve("WebView2");
    }

    /** Prefers the packaged x64 loader and then checks the local development fallback. */
    static @NotNull Optional<Path> loader() {
        String executable = System.getProperty("jpackage.app-path");
        Path programFiles = Path.of(System.getenv("ProgramFiles"));
        Path packaged = executable == null ? Path.of("target", "native")
                : Path.of(executable).resolveSibling("app");
        return Stream.of(
                packaged.resolve("WebView2Loader.dll").toAbsolutePath(),
                programFiles.resolve("WSL/wslsettings/WebView2Loader.dll")
        ).filter(Files::isRegularFile).findFirst();
    }

    /** Prevents construction of this Windows bootstrap utility. */
    private WindowsRuntime() {}
}
