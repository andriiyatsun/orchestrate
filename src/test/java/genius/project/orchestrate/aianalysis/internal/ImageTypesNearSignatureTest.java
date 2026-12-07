package genius.project.orchestrate.aianalysis.internal;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ImageTypesNearSignatureTest {

    @ParameterizedTest
    @MethodSource("nearSignatures")
    void rejectsContentWhoseHeaderDiffersInOneByte(byte[] bytes) {
        assertThat(ImageTypes.detect(bytes)).isEmpty();
    }

    static Stream<byte[]> nearSignatures() {
        return Stream.of(
                new byte[]{(byte) 0xFF, 0x00, (byte) 0xFF},
                new byte[]{(byte) 0xFF, (byte) 0xD8, 0x00},
                new byte[]{(byte) 0x89, 'X', 'N', 'G', 0, 0, 0, 0},
                new byte[]{(byte) 0x89, 'P', 'X', 'G', 0, 0, 0, 0},
                new byte[]{(byte) 0x89, 'P', 'N', 'X', 0, 0, 0, 0},
                new byte[]{'X', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'},
                new byte[]{'R', 'X', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'},
                new byte[]{'R', 'I', 'X', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'},
                new byte[]{'R', 'I', 'F', 'X', 0, 0, 0, 0, 'W', 'E', 'B', 'P'},
                new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'X', 'B', 'P'},
                new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'X', 'P'},
                new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'X'}
        );
    }
}
