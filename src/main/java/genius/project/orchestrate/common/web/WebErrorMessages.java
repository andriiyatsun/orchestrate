package genius.project.orchestrate.common.web;

import java.util.Map;

public final class WebErrorMessages {

    public static final String STATE_CHANGED = "Дію не виконано: стан даних змінився. Оновіть сторінку.";
    public static final String INVALID_INPUT = "Дію не виконано: дані запиту некоректні. Перевірте введені значення.";

    private static final Map<String, String> MESSAGES = Map.ofEntries(
            Map.entry("NOT_CURRENT_RESPONSIBLE", "Ви вже не відповідальні за цей обов’язок у поточному циклі."),
            Map.entry("NO_ACTIVE_ASSIGNMENT", "У обов’язку зараз немає відповідального: група виконання порожня."),
            Map.entry("ALREADY_PARTICIPANT", "Ви вже входите до групи виконання цього обов’язку."),
            Map.entry("USER_NOT_IN_ROTATION", "Користувач не входить до групи виконання цього обов’язку."),
            Map.entry("COMPLETION_ALREADY_EXISTS_FOR_CYCLE", "Виконання в цьому циклі вже відмічено."),
            Map.entry("COMPLETION_NOT_DELETABLE", "Підтверджене виконання видалити не можна."),
            Map.entry("COMPLETION_DELETE_FORBIDDEN", "Видалити виконання може лише його автор або менеджер обов’язків."),
            Map.entry("SELF_CONFIRMATION_NOT_ALLOWED", "Не можна підтверджувати власне виконання."),
            Map.entry("CONFIRMER_LACKS_PERMISSION", "Для підтвердження виконання потрібне право підтверджувати виконання."),
            Map.entry("CONFIRMER_NOT_HOUSEHOLD_MEMBER", "Підтверджувати виконання може лише мешканець цього дому."),
            Map.entry("INVALID_CONFIRMATION_STATUS", "Це виконання вже розглянуто."),
            Map.entry("ALREADY_HOUSEHOLD_MEMBER", "Ви вже є мешканцем цього дому."),
            Map.entry("INVITATION_CODE_EXPIRED", "Строк дії коду запрошення минув. Попросіть новий код."),
            Map.entry("INVITATION_CODE_NOT_FOUND", "Код запрошення не знайдено. Перевірте написання."),
            Map.entry("HOUSEHOLD_LIMIT_REACHED", "Досягнуто граничної кількості домогосподарств для одного користувача."),
            Map.entry("CANNOT_REMOVE_OWNER", "Власника не можна вилучити з дому."),
            Map.entry("OWNER_MUST_TRANSFER_OWNERSHIP", "Спершу передайте власність іншому мешканцю або видаліть дім."),
            Map.entry("OWNER_PERMISSIONS_IMMUTABLE", "Права власника змінити не можна."),
            Map.entry("SELF_PERMISSION_CHANGE_NOT_ALLOWED", "Не можна змінювати власні права."),
            Map.entry("PERMISSION_ESCALATION_NOT_ALLOWED", "Не можна надавати або відбирати права, яких у вас немає."),
            Map.entry("OWNERSHIP_TRANSFER_TO_SELF", "Ви вже є власником цього дому."),
            Map.entry("NOT_HOUSEHOLD_MEMBER", "Користувач не є мешканцем цього дому."),
            Map.entry("NOT_HOUSEHOLD_OWNER", "Цю дію може виконати лише власник дому."),
            Map.entry("SWAP_REQUEST_ALREADY_EXISTS", "Такий запит на обмін уже очікує відповіді."),
            Map.entry("SWAP_REQUEST_NOT_EDITABLE", "Запит на обмін уже розглянуто, змінити його не можна."),
            Map.entry("INVALID_SWAP_REQUEST_STATUS", "Запит на обмін уже розглянуто."),
            Map.entry("INVALID_SWAP_REQUEST_RECIPIENT", "Запит на обмін можна надіслати лише іншому учаснику групи."),
            Map.entry("NOT_SWAP_REQUEST_INITIATOR", "Змінювати запит на обмін може лише його автор."),
            Map.entry("NOT_SWAP_REQUEST_RECEIVER", "Відповісти на запит на обмін може лише його отримувач."),
            Map.entry("NOT_CHORE_PARTICIPANT", "Обидві сторони обміну мають входити до групи виконання."),
            Map.entry("NOT_IN_SAME_GROUP", "Обидві сторони обміну мають входити до однієї групи виконання."),
            Map.entry("SAME_USER_SWAP", "Не можна обмінятися чергою із самим собою."),
            Map.entry("SWAP_BLOCKED_BY_PENDING_COMPLETION", "Обмін неможливий, доки виконання поточного циклу очікує підтвердження."),
            Map.entry("SWAP_CONFLICTS_WITH_SCHEDULED_SWAP", "На цей цикл уже заплановано інший обмін."),
            Map.entry("SWAP_HAS_NO_EFFECT_IN_CYCLE", "Обмін нічого не змінить у вибраному циклі."),
            Map.entry("UNSUPPORTED_SWAP_TYPE", "Такий тип обміну не підтримується."),
            Map.entry("MISSING_CYCLE_NUMBER", "Для тимчасового обміну вкажіть номер циклу."),
            Map.entry("CYCLE_IN_PAST", "Номер циклу має бути в майбутньому."),
            Map.entry("CYCLE_TOO_FAR", "Тимчасовий обмін можна запланувати не далі ніж на 10 циклів уперед."),
            Map.entry("EMAIL_ALREADY_TAKEN", "Ця електронна пошта вже використовується."),
            Map.entry("INVALID_OLD_PASSWORD", "Поточний пароль введено неправильно."),
            Map.entry("INVALID_PERIOD", "Початок періоду має бути раніше за кінець."),
            Map.entry("NO_SUGGESTIONS_SELECTED", "Позначте хоча б один запропонований обов’язок."),
            Map.entry("CHORE_PROPOSAL_ALREADY_DECIDED", "Цю пропозицію вже розглянули."),
            Map.entry("REJECTION_COMMENT_TOO_LONG", "Коментар має містити не більше 500 символів."),
            Map.entry("AI_ANALYSIS_BUSY", "Зараз виконується забагато аналізів. Спробуйте трохи пізніше."),
            Map.entry("EMPTY_FILE", "Файл порожній. Оберіть фото кімнати."),
            Map.entry("UNSUPPORTED_IMAGE_TYPE", "Підтримуються лише фото у форматах JPEG, PNG та WebP."));

    private WebErrorMessages() {
    }

    public static String forCode(String code, String fallback) {
        return code == null ? fallback : MESSAGES.getOrDefault(code, fallback);
    }
}
