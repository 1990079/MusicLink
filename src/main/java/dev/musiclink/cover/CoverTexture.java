package dev.musiclink.cover;

import com.mojang.blaze3d.platform.NativeImage;
import dev.musiclink.util.Log;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.IOException;

/**
 * Keeps one dynamic texture ({@code musiclink:cover}) in sync with {@link CoverService}.
 * Must be touched from the render thread only.
 */
public final class CoverTexture {

    private static final Identifier ID = Identifier.fromNamespaceAndPath("musiclink", "cover");

    private static DynamicTexture texture;
    private static long appliedVersion = -1;
    private static int width;
    private static int height;

    private CoverTexture() {
    }

    public static Identifier id() {
        return ID;
    }

    public static int width() {
        return width;
    }

    public static int height() {
        return height;
    }

    /**
     * Uploads a new cover if the service published one since the last call.
     *
     * @return {@code true} when a texture is ready to be blitted
     */
    public static boolean sync() {
        CoverService service = CoverService.get();
        long version = service.version();
        if (version != appliedVersion) {
            appliedVersion = version;
            byte[] bytes = service.image();
            if (bytes == null) {
                width = 0;
                height = 0;
            } else {
                upload(bytes);
            }
        }
        return width > 0;
    }

    private static void upload(byte[] bytes) {
        try {
            NativeImage image = NativeImage.read(toPng(bytes));
            if (texture == null) {
                texture = new DynamicTexture(() -> "musiclink:cover", image);
                Minecraft.getInstance().getTextureManager().register(ID, texture);
            } else {
                texture.setPixels(image);
                texture.upload();
            }
            width = texture.getPixels().getWidth();
            height = texture.getPixels().getHeight();
        } catch (IOException | RuntimeException e) {
            width = 0;
            height = 0;
            Log.warn("封面解码失败: {}", e.toString());
        }
    }

    /** Online covers are usually JPEG, and {@link NativeImage} only decodes PNG. */
    private static byte[] toPng(byte[] bytes) throws IOException {
        if (bytes.length > 8 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N') {
            return bytes;
        }
        java.awt.image.BufferedImage source = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
        if (source == null) {
            throw new IOException("unsupported image format (" + bytes.length + " bytes)");
        }
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(Math.max(4096, bytes.length));
        javax.imageio.ImageIO.write(source, "png", out);
        return out.toByteArray();
    }
}
