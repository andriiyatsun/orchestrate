package genius.project.orchestrate.chore;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ChoreDifficultyTest {

    @Test
    @DisplayName("ваги складності зростають від легкої до складної")
    void weights_growWithDifficulty() {
        assertThat(ChoreDifficulty.EASY.weight()).isEqualTo(1);
        assertThat(ChoreDifficulty.MEDIUM.weight()).isEqualTo(2);
        assertThat(ChoreDifficulty.HARD.weight()).isEqualTo(3);
    }

    @Test
    @DisplayName("без значення складність середня")
    void orDefault_returnsMediumForNull() {
        assertThat(ChoreDifficulty.orDefault(null)).isEqualTo(ChoreDifficulty.MEDIUM);
        assertThat(ChoreDifficulty.orDefault(ChoreDifficulty.EASY)).isEqualTo(ChoreDifficulty.EASY);
    }

    @ParameterizedTest
    @CsvSource({"1, EASY", "10, EASY", "11, MEDIUM", "30, MEDIUM", "31, HARD", "240, HARD"})
    @DisplayName("складність за орієнтовним часом виконання")
    void fromEstimatedMinutes_mapsToLevel(int minutes, ChoreDifficulty expected) {
        assertThat(ChoreDifficulty.fromEstimatedMinutes(minutes)).isEqualTo(expected);
    }
}
