package dev.masterji.desktop.navigation;

import org.jetbrains.annotations.NotNull;

import java.net.URI;
import java.util.Locale;

/** Classifies destinations before the session chooses a browser or the embedded view. */
public final class Navigation {
    /** Distinguishes MasterJi pages, other HTTPS destinations and rejected URLs. */
    public enum Target {
        /** An approved MasterJi page that can use the desktop bridge. */
        APP,

        /** A third-party destination subject to the session's sign-in and user-click rules. */
        EXTERNAL,

        /** A malformed or disallowed URL that must be cancelled. */
        BLOCKED
    }

    /** Checks the parsed host, credentials, scheme and port. Malformed links are blocked. */
    public static @NotNull Target classify(@NotNull String link) {
        try {
            URI uri = URI.create(link);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null
                    || uri.getHost() == null || (uri.getPort() != -1 && uri.getPort() != 443)) {
                return Target.BLOCKED;
            }
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            return host.equals("masterji.co") || host.endsWith(".masterji.co")
                    ? Target.APP : Target.EXTERNAL;
        } catch (IllegalArgumentException _) {
            return Target.BLOCKED;
        }
    }

    /** Identifies sign-in routes after the caller has checked the destination with {@link #classify}. */
    public static boolean isSignIn(@NotNull URI uri) {
        if (uri.getHost() == null) return false;
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getPath();
        return host.equals("accounts.google.com")
                || (host.equals("github.com") && (path.equals("/login") || path.startsWith("/login/")
                    || path.equals("/session") || path.startsWith("/sessions/")));
    }

    /** Prevents instantiation of this stateless URL policy. */
    private Navigation() {}
}
