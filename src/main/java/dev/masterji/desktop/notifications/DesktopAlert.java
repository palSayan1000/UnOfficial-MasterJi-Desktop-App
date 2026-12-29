package dev.masterji.desktop.notifications;

import org.jetbrains.annotations.NotNull;

/** Windows only receives fixed, local messages. Never put chat or account details on the lock screen. */
public enum DesktopAlert {
    /** The notice board has new activity. */
    NOTICE("Notice board", "New activity on the MasterJi notice board."),

    /** An unread indicator increased after the page finished loading. */
    MESSAGE("Town Halls", "You have new activity in a conversation."),

    /** A voice Space became live after the initial page snapshot. */
    SPACE("Live Space", "A voice Space is live. Open Town Halls to join."),

    /** A class or event has gone live. */
    CLASS("Live class", "A class or event is live on MasterJi."),

    /** An upcoming deadline entered the reminder window. */
    DEADLINE("Due soon", "A MasterJi deadline is less than one hour away."),

    /** A sample alert requested explicitly from the system menu. */
    TEST("Test notification", "Keep MasterJi open or minimized to receive alerts.");

    /** Short category label shown beside the application name. */
    private final String title;

    /** Fixed notification text suitable for the Windows lock screen. */
    private final String body;

    /** Defines the two fixed strings passed to the Windows notification area. */
    DesktopAlert(@NotNull String title, @NotNull String body) {
        this.title = title;
        this.body = body;
    }

    /** Returns the short category label displayed beside MasterJi. */
    public @NotNull String title() { return title; }

    /** Returns the message suitable for display on the lock screen. */
    public @NotNull String body() { return body; }
}
