package dev.masterji.desktop.updates;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Guards numeric release ordering and the subset of Git tags accepted by the desktop installer. */
class VersionTest {
    /** The Maven and GitHub spellings must resolve to the same notification marker. */
    @Test
    void normalizesReleasePrefixes() {
        assertEquals(Version.parse("0.1.0"), Version.parse("v0.1.0"));
        assertEquals("2.0.1", Version.parse("V2.0.1").toString());
    }

    /** Prevents lexical comparison errors and downgrades at component boundaries. */
    @Test
    void comparesEachComponentNumerically() {
        assertTrue(Version.parse("1.10.0").compareTo(Version.parse("1.9.99")) > 0);
        assertTrue(Version.parse("1.10.0").compareTo(Version.parse("1.10.1")) < 0);
        assertTrue(Version.parse("2.0.0").compareTo(Version.parse("1.99.99")) > 0);
        assertEquals(0, Version.parse("1.0.0").compareTo(Version.parse("v1.0.0")));
    }

    /** Rejects preview tags, oversized numbers and strings that could change a release URL. */
    @Test
    void rejectsAmbiguousTags() {
        for (String tag : new String[]{"", "v1", "1.2", "1.01.0", "1.0.0-beta", "v1.0.0?x=3",
                "v1.0.0/../other", "9999999999999999.1.1", " 1.0.0", "v1.0.0\n"}) {
            assertThrows(IllegalArgumentException.class, () -> Version.parse(tag), tag);
        }
    }
}
