package dev.masterji.desktop.updates;

import jakarta.json.Json;
import jakarta.json.JsonValue;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

/** Reads public release metadata over HTTPS. No WebView2 cookies or GitHub credentials are used. */
final class GitHubReleases implements UpdateChecker.Source {
    /** Validated owner and repository used to construct both GitHub URLs. */
    private final String repository;

    /** Accepts only an owner and repository name. Never take a server or URL from the page. */
    GitHubReleases(@NotNull String repository) {
        if (!repository.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_-][A-Za-z0-9._-]{0,99}")) {
            throw new IllegalArgumentException("Expected a GitHub owner/repository");
        }
        this.repository = repository;
    }

    /** Limits latency and specifies the public GitHub REST representation. */
    @NotNull HttpRequest request() {
        return HttpRequest.newBuilder(URI.create("https://api.github.com/repos/" + repository + "/releases/latest"))
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "MasterJi-Desktop")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2026-03-10")
                .GET().build();
    }

    /** Uses a bounded response body and refuses redirects to other repositories or hosts. */
    @Override
    public @NotNull Optional<UpdateChecker.Release> latest() throws IOException, InterruptedException {
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
                .followRedirects(HttpClient.Redirect.NEVER).build()) {
            var response = client.send(request(), BodyHandlers.limiting(
                    BodyHandlers.ofString(StandardCharsets.UTF_8), 1_048_576));
            return parse(response.statusCode(), response.body());
        }
    }

    /** Reconstructs the release page from the configured repository and a strictly validated tag. */
    @NotNull Optional<UpdateChecker.Release> parse(int status, @NotNull String body) throws IOException {
        if (status == 404) return Optional.empty();
        if (status != 200) throw new IOException("GitHub returned HTTP " + status);
        try (var reader = Json.createReader(new StringReader(body))) {
            var json = reader.readObject();
            if (json.get("draft") != JsonValue.FALSE || json.get("prerelease") != JsonValue.FALSE) {
                return Optional.empty();
            }
            String tag = json.getString("tag_name", "");
            Version version = Version.parse(tag);
            URI page = URI.create("https://github.com/" + repository + "/releases/tag/" + tag);
            return Optional.of(new UpdateChecker.Release(version, page));
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid GitHub release metadata", invalid);
        }
    }
}
