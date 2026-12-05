package common.net;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

/**
 * Utilidades para enviar imagenes dentro de mensajes JSON.
 * Las imagenes viajan como texto Base64 (JSON no admite bytes binarios).
 */
public final class ImageUtils {

    private ImageUtils() {
    }

    public static byte[] readImage(String path) throws IOException {
        return Files.readAllBytes(Path.of(path));
    }

    public static String toBase64(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    /** @throws IllegalArgumentException si el texto no es Base64 valido. */
    public static byte[] fromBase64(String base64) {
        return Base64.getDecoder().decode(base64);
    }
}
