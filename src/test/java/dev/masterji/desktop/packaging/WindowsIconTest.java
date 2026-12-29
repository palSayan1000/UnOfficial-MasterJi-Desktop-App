package dev.masterji.desktop.packaging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks the actual ICO directory and PNGs consumed by jpackage. */
class WindowsIconTest {
    /** Windows can read every image, including the 256-pixel desktop icon. */
    @Test
    void writesAllLauncherResolutions(@TempDir Path directory) throws IOException {
        var file = directory.resolve("MasterJi.ico");
        WindowsIcon.main(new String[]{file.toString()});
        byte[] bytes = Files.readAllBytes(file);
        var header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int[] sizes = {16, 24, 32, 48, 64, 128, 256};
        assertEquals(0, header.getShort());
        assertEquals(1, header.getShort());
        assertEquals(sizes.length, header.getShort());

        int offset = 6 + sizes.length * 16;
        for (int size : sizes) {
            assertEquals((byte) size, header.get());
            assertEquals((byte) size, header.get());
            assertEquals(0, header.getShort());
            assertEquals(1, header.getShort());
            assertEquals(32, header.getShort());
            int length = header.getInt();
            assertEquals(offset, header.getInt());
            var image = ImageIO.read(new ByteArrayInputStream(bytes, offset, length));
            assertNotNull(image);
            assertEquals(size, image.getWidth());
            assertEquals(size, image.getHeight());
            assertTrue(image.getColorModel().hasAlpha());
            offset += length;
        }
        assertEquals(bytes.length, offset);
    }

    /** A malformed script invocation must fail before writing any file. */
    @Test
    void requiresExactlyOneOutputFile() {
        assertThrows(IllegalArgumentException.class, () -> WindowsIcon.main(new String[0]));
        assertThrows(IllegalArgumentException.class, () -> WindowsIcon.main(new String[]{"a", "b"}));
    }
}
