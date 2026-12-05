package genius.project.orchestrate.household;

import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.household.internal.HouseholdAccess;
import genius.project.orchestrate.identity.TokenAuthentication;
import genius.project.orchestrate.user.UserPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HouseholdAccessTest {

    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID USER_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");

    private final HouseholdClient householdClient = mock(HouseholdClient.class);
    private final HouseholdAccess householdAccess = new HouseholdAccess(householdClient);

    @Test
    @DisplayName("Гілка з токеном: право з claims підтверджується без звернення до БД")
    void hasPermission_TokenAuthentication_ReadsFromClaims() {
        Authentication auth = tokenWith(Map.of(HOUSEHOLD_ID.toString(), List.of("MANAGE_MEMBERS")));

        assertThat(householdAccess.hasPermission(auth, HOUSEHOLD_ID, "MANAGE_MEMBERS")).isTrue();
        assertThat(householdAccess.isMember(auth, HOUSEHOLD_ID)).isTrue();
        verify(householdClient, never()).hasPermission(any(), any(), any());
        verify(householdClient, never()).isMember(any(), any());
    }

    @Test
    @DisplayName("Права, якого немає в токені, перевіряється в БД: видане після входу право діє одразу")
    void hasPermission_MissingInToken_ConfirmedByClient() {
        Authentication auth = tokenWith(Map.of(HOUSEHOLD_ID.toString(), List.of("MANAGE_MEMBERS")));
        when(householdClient.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_CHORES))
                .thenReturn(false);

        assertThat(householdAccess.hasPermission(auth, HOUSEHOLD_ID, "MANAGE_CHORES")).isFalse();
        verify(householdClient).hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_CHORES);
    }

    @Test
    @DisplayName("Дім, створений після входу, визнається за даними БД")
    void isMember_HouseholdMissingInToken_ConfirmedByClient() {
        Authentication auth = tokenWith(Map.of());
        when(householdClient.isMember(HOUSEHOLD_ID, USER_ID)).thenReturn(true);

        assertThat(householdAccess.isMember(auth, HOUSEHOLD_ID)).isTrue();
    }

    @Test
    @DisplayName("isSelf порівнює ідентифікатор із поточним користувачем")
    void isSelf_ComparesWithPrincipal() {
        Authentication auth = tokenWith(Map.of());

        assertThat(householdAccess.isSelf(auth, USER_ID)).isTrue();
        assertThat(householdAccess.isSelf(auth, HOUSEHOLD_ID)).isFalse();
        assertThat(householdAccess.isSelf(auth, null)).isFalse();
    }

    private static Authentication tokenWith(Map<String, List<String>> households) {
        UserPrincipal principal = new UserPrincipal(USER_ID, "user@orchestrate.test", "User", "hash", true);
        return new TokenAuthentication(principal, Map.of("households", households), null);
    }

    @Test
    @DisplayName("Fallback: звичайна автентифікація (сесія) йде в HouseholdClient")
    void hasPermission_FallbackToClient() {
        UserPrincipal principal = new UserPrincipal(USER_ID, "user@orchestrate.test", "User", "hash", true);
        Authentication auth = UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities());

        when(householdClient.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_MEMBERS))
                .thenReturn(true);

        assertThat(householdAccess.hasPermission(auth, HOUSEHOLD_ID, "MANAGE_MEMBERS")).isTrue();
        verify(householdClient).hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_MEMBERS);
    }

    @Test
    @DisplayName("Автентифікація без UserPrincipal — false без звернення до домогосподарств")
    void hasPermission_ForeignPrincipal_ReturnsFalse() {
        Authentication foreign = new UsernamePasswordAuthenticationToken("someone", null, List.of());

        assertThat(householdAccess.hasPermission(foreign, HOUSEHOLD_ID, "MANAGE_MEMBERS")).isFalse();
        verify(householdClient, never()).hasPermission(any(), any(), any());
    }
}