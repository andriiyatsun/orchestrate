package genius.project.orchestrate.chore;

public enum ChoreDifficulty {

    EASY("Легка", 1),
    MEDIUM("Середня", 2),
    HARD("Складна", 3);

    private final String label;
    private final int weight;

    ChoreDifficulty(String label, int weight) {
        this.label = label;
        this.weight = weight;
    }

    public String label() {
        return label;
    }

    public int weight() {
        return weight;
    }

    public static ChoreDifficulty orDefault(ChoreDifficulty difficulty) {
        return difficulty == null ? MEDIUM : difficulty;
    }

    public static ChoreDifficulty fromEstimatedMinutes(int minutes) {
        if (minutes <= 10) {
            return EASY;
        }
        return minutes <= 30 ? MEDIUM : HARD;
    }
}
