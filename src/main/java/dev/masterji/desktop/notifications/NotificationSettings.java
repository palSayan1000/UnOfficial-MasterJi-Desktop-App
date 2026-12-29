package dev.masterji.desktop.notifications;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** The mute preference lives beside the browser profile and survives version updates. */
public final class NotificationSettings {
    /** Presence of this per-user marker disables automatic notifications. */
    private final Path mutedFile;

    /** Directory created on the first write, including for relative profile paths. */
    private final Path directory;

    /** Resolves the mute marker relative to the current Windows user’s app data. */
    public NotificationSettings(@NotNull Path directory) {
        this.directory = directory;
        mutedFile = directory.resolve("notifications-muted");
    }

    /** Notifications default to enabled when the mute marker is absent. */
    public boolean enabled() {
        return !Files.exists(mutedFile);
    }

    /** Persists the preference before the window updates its menu check mark. */
    public void setEnabled(boolean enabled) throws IOException {
        if (enabled) {
            Files.deleteIfExists(mutedFile);
        } else {
            Files.createDirectories(directory);
            Files.writeString(mutedFile, "");
        }
    }
}
