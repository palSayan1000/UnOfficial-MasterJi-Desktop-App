package dev.masterji.desktop.updates;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises the public release request and response contract with offline JSON fixtures. */
class GitHubReleasesTest {
    /** Public repository fixture used to construct offline API requests. */
    private final GitHubReleases feed = new GitHubReleases("owner/desktop-app");

    /** Metadata checks require neither a GitHub token nor the user's MasterJi session. */
    @Test
    void requestUsesOnlyThePublicReleaseEndpoint() {
        var request = feed.request();
        assertEquals("GET", request.method());
        assertEquals(URI.create("https://api.github.com/repos/owner/desktop-app/releases/latest"), request.uri());
        assertEquals(Duration.ofSeconds(15), request.timeout().orElseThrow());
        assertTrue(request.headers().firstValue("Authorization").isEmpty());
        assertTrue(request.headers().firstValue("Cookie").isEmpty());
        assertTrue(request.headers().firstValue("User-Agent").isPresent());
    }

    /** Prevents configuration from changing the host, API path or query. */
    @Test
    void acceptsOnlyOwnerAndRepository() {
        for (String repo : new String[]{"https://example.org/x", "owner/../other", "owner/name?ref=x",
                "owner/name#tag", "owner//name", "owner/..", "owner", ""}) {
            assertThrows(IllegalArgumentException.class, () -> new GitHubReleases(repo), repo);
        }
    }

    /** A returned URL is never trusted as the desktop browser destination. */
    @Test
    void usesTheConfiguredRepositoryAndValidatedTag() throws IOException {
        var release = feed.parse(200, """
                {"tag_name":"v1.10.0","draft":false,"prerelease":false,
                 "html_url":"https://example.org/other","assets":[{"browser_download_url":"file:///bad"}]}
                """).orElseThrow();
        assertEquals(Version.parse("1.10.0"), release.version());
        assertEquals(URI.create("https://github.com/owner/desktop-app/releases/tag/v1.10.0"), release.page());
    }

    /** An unpublished or empty repository is normal before the first Windows release. */
    @Test
    void handlesMissingReleasesAndExcludesPreviews() throws IOException {
        assertTrue(feed.parse(404, "").isEmpty());
        for (String flags : new String[]{"\"draft\":true,\"prerelease\":false",
                "\"draft\":false,\"prerelease\":true", "\"draft\":false"}) {
            assertTrue(feed.parse(200, "{\"tag_name\":\"v1.0.0\"," + flags + "}").isEmpty());
        }
    }

    /** Distinguishes transport errors from an empty feed without attempting to follow redirects. */
    @Test
    void handlesRateLimitsRedirectsAndServerErrors() {
        for (int status : new int[]{301, 302, 403, 429, 500, 503}) {
            assertThrows(IOException.class, () -> feed.parse(status, ""));
        }
    }

    /** A failed response must never reach a browser or an update prompt. */
    @Test
    void rejectsDamagedMetadataAndUnsafeTags() {
        for (String body : new String[]{"not JSON", "[]", "{\"draft\":false,\"prerelease\":false}",
                "{\"tag_name\":\"v1.0.0#x\",\"draft\":false,\"prerelease\":false}"}) {
            assertThrows(IOException.class, () -> feed.parse(200, body), body);
        }
    }
}
