package dev.masterji.desktop.config;

import io.quarkus.runtime.configuration.DurationConverter;
import io.smallrye.config.SmallRyeConfigBuilder;
import io.smallrye.config.source.yaml.YamlConfigSource;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises the same YAML mapping as the desktop entry point without launching the UI. */
class DesktopConfigTest {
    /** Loads the packaged defaults through SmallRye so renamed keys and conversion errors surface here. */
    @Test
    void shippedYamlMapsToDesktopSettings() throws IOException {
        var resource = DesktopConfig.class.getResource("/application.yml");
        assertNotNull(resource);
        var settings = new SmallRyeConfigBuilder()
                .withSources(new YamlConfigSource(resource))
                .withConverter(Duration.class, 100, new DurationConverter())
                .withMapping(DesktopConfig.class)
                .build()
                .getConfigMapping(DesktopConfig.class);

        assertEquals(URI.create("https://www.masterji.co/dashboard"), settings.dashboard());
        assertEquals(Duration.ofSeconds(30), settings.startupTimeout());
        assertTrue(settings.automaticUpdates());
        assertEquals("palSayan1000/UnOfficial-MasterJi-Desktop-App", settings.updateRepository());
    }
}
