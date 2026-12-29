import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Builds the app's multi-resolution Windows icon from the bundled MasterJi logo. */
class Icon {
    /** Writes a multi-size ICO to the path in the first argument for use by jpackage. */
    public static void main(String[] args) throws Exception {
        var logo = ImageIO.read(Path.of("src/main/resources/windows/masterji.png").toFile());
        int[] sizes = {16, 24, 32, 48, 64, 128, 256};
        var ico = ByteBuffer.allocate(256 * 1024).order(ByteOrder.LITTLE_ENDIAN);
        ico.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length);
        int offset = 6 + 16 * sizes.length;
        for (int size : sizes) {
            var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            var g = image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(logo, 0, 0, size, size, null);
            g.dispose();
            var png = new ByteArrayOutputStream();
            ImageIO.write(image, "png", png);
            ico.put((byte) size).put((byte) size).putShort((short) 0);
            ico.putShort((short) 1).putShort((short) 32).putInt(png.size()).putInt(offset);
            ico.put(offset, png.toByteArray());
            offset += png.size();
        }
        Files.write(Path.of(args[0]), java.util.Arrays.copyOf(ico.array(), offset));
    }
}
