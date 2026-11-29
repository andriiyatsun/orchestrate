package genius.project.orchestrate.aianalysis;

/**
 * Придатність фото для аналізу. Якщо статус відмінний від USABLE, список пропозицій має бути порожнім.
 */
public enum PhotoStatus {
    USABLE,
    POOR_QUALITY,
    NOT_A_ROOM
}
