package cl.duoc.louaraya.common;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;

public final class JpegPhoto {
    private static final int MAX_BYTES = 2 * 1024 * 1024;

    private JpegPhoto() {}

    public static byte[] read(InputStream input) throws IOException {
        return validate(input.readNBytes(MAX_BYTES + 1));
    }

    public static byte[] fromBase64(String encoded) {
        if (encoded.length() > 4 * ((MAX_BYTES + 2) / 3)) throw invalid();
        try {
            return validate(Base64.getDecoder().decode(encoded));
        } catch (IllegalArgumentException malformed) {
            throw invalid();
        }
    }

    public static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    public static ResponseEntity<byte[]> response(byte[] bytes) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CacheControl.noStore()).body(bytes);
    }

    private static byte[] validate(byte[] bytes) {
        if (bytes.length < 4 || bytes.length > MAX_BYTES ||
                (bytes[0] & 255) != 255 || (bytes[1] & 255) != 216) throw invalid();
        try (var image = new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(image);
            if (!readers.hasNext()) throw invalid();
            var reader = readers.next();
            try {
                reader.setInput(image, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || width > 2048 || height < 1 || height > 2048) throw invalid();
                return bytes;
            } finally {
                reader.dispose();
            }
        } catch (IOException malformed) {
            throw invalid();
        }
    }

    private static ApiFailure invalid() {
        return ApiFailure.badRequest("La foto debe ser JPEG de hasta 2 MB y 2048 píxeles por lado.");
    }
}
