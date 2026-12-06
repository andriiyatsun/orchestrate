package genius.project.orchestrate.aianalysis.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ImageTypesTest {

    @Test
    @DisplayName("JPEG визначається за сигнатурою FF D8 FF")
    void jpeg() {
        assertThat(ImageTypes.detect(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00}))
                .contains("image/jpeg");
    }

    @Test
    @DisplayName("PNG визначається за сигнатурою 89 PNG")
    void png() {
        assertThat(ImageTypes.detect(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'}))
                .contains("image/png");
    }

    @Test
    @DisplayName("WebP визначається за контейнером RIFF....WEBP")
    void webp() {
        assertThat(ImageTypes.detect(new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'}))
                .contains("image/webp");
    }

    @Test
    @DisplayName("інший вміст і надто короткий файл не розпізнаються")
    void unsupported() {
        assertThat(ImageTypes.detect("GIF89a".getBytes())).isEmpty();
        assertThat(ImageTypes.detect(new byte[]{(byte) 0xFF, (byte) 0xD8})).isEmpty();
        assertThat(ImageTypes.detect(new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'A', 'V', 'I', ' '})).isEmpty();
    }
}
