package genius.project.orchestrate.aianalysis.internal;

import org.springframework.http.MediaType;

import java.util.Optional;

final class ImageTypes {

    static final String IMAGE_WEBP_VALUE = "image/webp";

    private ImageTypes() {
    }

    static Optional<String> detect(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return Optional.of(MediaType.IMAGE_JPEG_VALUE);
        }
        if (bytes.length >= 8 && bytes[0] == (byte) 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') {
            return Optional.of(MediaType.IMAGE_PNG_VALUE);
        }
        if (bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return Optional.of(IMAGE_WEBP_VALUE);
        }
        return Optional.empty();
    }
}
