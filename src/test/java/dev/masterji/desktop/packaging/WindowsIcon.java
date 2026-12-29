package dev.masterji.desktop.packaging;

import org.jetbrains.annotations.NotNull;

import javax.imageio.ImageIO;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Builds a multi-resolution Windows icon from the same logo used by the window and tray. */
public final class WindowsIcon {
    /** Sizes used by Explorer, desktop shortcuts and high-DPI displays. */
    private static final List<Integer> SIZES = List.of(16, 24, 32, 48, 64, 128, 256);

    /** ICO files begin with a six-byte header and one 16-byte directory entry per image. */
    private static final int DIRECTORY_SIZE = 6 + 16 * SIZES.size();

    /** Only the packaging script invokes this utility. */
    private WindowsIcon() {}

    /** Writes the icon to the single output path supplied by package.ps1. */
    public static void main(@NotNull String @NotNull [] args) throws IOException {
        if (args.length != 1) {
            throw new IllegalArgumentException("Expected the output .ico path");
        }

        try (var input = WindowsIcon.class.getResourceAsStream("/windows/masterji.png")) {
            if (input == null) {
                throw new IOException("Missing windows/masterji.png in the application resources");
            }
            var logo = ImageIO.read(input);
            if (logo == null) {
                throw new IOException("Cannot decode the MasterJi logo");
            }
            writeIcon(logo, Path.of(args[0]));
        }
    }

    /** Stores PNG offsets relative to the beginning of the ICO file. */
    private static void writeIcon(@NotNull BufferedImage logo, @NotNull Path output) throws IOException {
        var directory = ByteBuffer.allocate(DIRECTORY_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        directory.putShort((short) 0).putShort((short) 1).putShort((short) SIZES.size());
        var images = new ByteArrayOutputStream();

        for (int size : SIZES) {
            int start = images.size();
            ImageIO.write(scale(logo, size), "png", images);
            // ICO encodes 256 pixels as a zero byte.
            directory.put((byte) size).put((byte) size).putShort((short) 0);
            directory.putShort((short) 1).putShort((short) 32);
            directory.putInt(images.size() - start).putInt(DIRECTORY_SIZE + start);
        }

        try (var file = Files.newOutputStream(output)) {
            file.write(directory.array());
            images.writeTo(file);
        }
    }

    /** Preserves transparent edges when resizing the logo for Windows. */
    private static @NotNull BufferedImage scale(@NotNull BufferedImage logo, int size) {
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(logo, 0, 0, size, size, null);
        } finally {
            graphics.dispose();
        }
        return image;
    }
}
