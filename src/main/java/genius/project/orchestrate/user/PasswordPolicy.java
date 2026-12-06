package genius.project.orchestrate.user;

/** Єдині обмеження довжини пароля для реєстрації, зміни пароля й облікового запису адміністратора. */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 128;

    private PasswordPolicy() {
    }
}
