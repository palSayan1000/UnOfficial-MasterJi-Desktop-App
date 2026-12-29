package dev.masterji.desktop.updates;

import org.jetbrains.annotations.NotNull;

import java.util.regex.Pattern;

/**
 * A numeric Windows release version. The parser rejects preview labels and arbitrary Git refs.
 * @param major first version component
 * @param minor second version component
 * @param patch third version component
 */
record Version(int major, int minor, int patch) implements Comparable<Version> {
    /** Three bounded numeric components with an optional Git tag prefix. */
    private static final Pattern STABLE = Pattern.compile("[vV]?(0|[1-9]\\d{0,8})[.](0|[1-9]\\d{0,8})[.](0|[1-9]\\d{0,8})");

    /** Parses a Maven version or a release tag such as {@code v1.10.2}. */
    static @NotNull Version parse(@NotNull String value) {
        var match = STABLE.matcher(value);
        if (!match.matches()) throw new IllegalArgumentException("Expected a stable major.minor.patch version");
        return new Version(Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)),
                Integer.parseInt(match.group(3)));
    }

    /** Compares each component numerically, including transitions such as 1.9 to 1.10. */
    @Override
    public int compareTo(@NotNull Version other) {
        int result = Integer.compare(major, other.major);
        if (result == 0) result = Integer.compare(minor, other.minor);
        if (result == 0) result = Integer.compare(patch, other.patch);
        return result;
    }

    /** Provides a canonical identity for notification history across differently prefixed tags. */
    @Override
    public @NotNull String toString() {
        return major + "." + minor + "." + patch;
    }
}
