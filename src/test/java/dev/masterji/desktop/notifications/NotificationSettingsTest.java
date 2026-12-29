package dev.masterji.desktop.notifications;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises the on-disk mute preference in an isolated directory. */
class NotificationSettingsTest {
    /** Recreates the settings object between writes to simulate separate launches. */
    @Test
    void muteAndUnmuteSurviveRestarts(@TempDir Path directory) throws IOException {
        var settings = new NotificationSettings(directory);
        assertTrue(settings.enabled());
        settings.setEnabled(false);
        var nextLaunch = new NotificationSettings(directory);
        assertFalse(nextLaunch.enabled());
        nextLaunch.setEnabled(true);
        assertTrue(new NotificationSettings(directory).enabled());
    }
}
