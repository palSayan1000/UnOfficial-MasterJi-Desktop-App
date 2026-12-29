package dev.masterji.desktop.webview;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** Only the two first-party web origins can participate in desktop integration. */
final class DesktopPage {
    /** Page observer and layout adjustments installed together after navigation. */
    static final String SCRIPT = resource("desktop.js") + "\n" + resource("layout.js");

    /** Directory lookup run only when requested from the window menu. */
    static final String SPACES = resource("spaces.js");

    /** Restricts the desktop bridge to HTTPS on the apex and www hosts at the default port. */
    static boolean trusted(@NotNull String source) {
        try {
            URI uri = URI.create(source);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getRawUserInfo() == null
                    && (uri.getPort() == -1 || uri.getPort() == 443)
                    && ("www.masterji.co".equalsIgnoreCase(uri.getHost())
                        || "masterji.co".equalsIgnoreCase(uri.getHost()));
        } catch (IllegalArgumentException _) {
            return false;
        }
    }

    /** Loads a UTF-8 script from the application classpath and fails fast if it is missing. */
    private static @NotNull String resource(@NotNull String name) {
        try (var stream = DesktopPage.class.getResourceAsStream("/webview/" + name)) {
            if (stream == null) throw new IllegalStateException("Missing WebView resource " + name);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Prevents construction of the static script catalog. */
    private DesktopPage() {}
}
