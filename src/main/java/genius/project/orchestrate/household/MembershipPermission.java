package genius.project.orchestrate.household;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.EnumSet;
import java.util.Set;

@Schema(description = """
        Гранульоване адміністративне право на рівні домогосподарства: \
        MANAGE_CHORES — створювати, змінювати й видаляти обов'язки; \
        CONFIRM_COMPLETIONS — підтверджувати виконання; \
        ASSIGN_PARTICIPANTS — додавати іншого мешканця до групи виконання вручну; \
        INVITE_MEMBERS — керувати кодом запрошення; \
        MANAGE_MEMBERS — видаляти учасників та змінювати їхні права.""")
public enum MembershipPermission {
    MANAGE_CHORES,
    CONFIRM_COMPLETIONS,
    ASSIGN_PARTICIPANTS,
    INVITE_MEMBERS,
    MANAGE_MEMBERS;

    /** Повний набір прав: його отримує власник дому і новий власник після передачі. */
    public static Set<MembershipPermission> all() {
        return EnumSet.allOf(MembershipPermission.class);
    }

    /** Права нового мешканця: лише підтвердження виконань, без адміністративних прав. */
    public static Set<MembershipPermission> defaultForNewMember() {
        return EnumSet.of(CONFIRM_COMPLETIONS);
    }
}