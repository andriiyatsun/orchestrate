package genius.project.orchestrate.household.internal;

import genius.project.orchestrate.household.exception.OwnerMustTransferOwnershipException;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.dto.HouseholdCreatedResponse;
import genius.project.orchestrate.household.dto.HouseholdResponse;
import genius.project.orchestrate.household.dto.InvitationCodeResponse;
import genius.project.orchestrate.household.dto.MembershipResponse;
import genius.project.orchestrate.household.dto.UserHouseholdResponse;
import genius.project.orchestrate.household.internal.domain.InvitationCode;
import genius.project.orchestrate.household.internal.domain.Membership;
import genius.project.orchestrate.household.internal.domain.UserHousehold;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.TestcontainersConfiguration;
import genius.project.orchestrate.user.UserPrincipal;
import genius.project.orchestrate.user.UserService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Бізнес-сценарії {@code HouseholdService} на реальних JPA-репозиторіях і схемі PostgreSQL.
 */
@SpringBootTest
@Transactional
@Import(TestcontainersConfiguration.class)
class HouseholdServiceIntegrationTest {

    @Autowired
    private HouseholdService householdService;

    @Autowired
    private UserService userService;

    @Autowired
    private EntityManager entityManager;

    private UUID owner;
    private UUID member;

    @BeforeEach
    void setUp() {
        owner = userService.createUser("Власник", "owner@example.com", "owner-pass-123").id();
        member = userService.createUser("Учасник", "member@example.com", "member-pass-123").id();
    }

    @Test
    @DisplayName("створення → код → приєднання → передача власності → вихід: стан зберігається в БД")
    void fullOwnershipLifecycle() {
        actAs(owner);
        HouseholdCreatedResponse household = householdService.createHousehold("Квартира");
        InvitationCodeResponse code = householdService.createInvitationCode(household.id());
        flushAndClear();

        actAs(member);
        MembershipResponse joined = householdService.joinByInvitationCode(code.code().toLowerCase());
        flushAndClear();
        assertThat(joined.permissions()).isEqualTo(MembershipPermission.defaultForNewMember());

        List<UserHouseholdResponse> ofMember = householdService.listHouseholdsOfUser(member);
        assertThat(ofMember).singleElement().satisfies(uh -> {
            assertThat(uh.householdId()).isEqualTo(household.id());
            assertThat(uh.owner()).isFalse();
        });

        actAs(owner);
        assertThatThrownBy(() -> householdService.removeMember(household.id(), owner, false))
                .isInstanceOf(OwnerMustTransferOwnershipException.class);

        householdService.transferOwnership(household.id(), member);
        flushAndClear();
        assertThat(householdService.getMember(household.id(), member).permissions())
                .isEqualTo(MembershipPermission.all());

        householdService.removeMember(household.id(), owner, false);
        flushAndClear();

        actAs(member);
        assertThat(householdService.getHousehold(household.id()).owner().id()).isEqualTo(member);
        assertThat(householdService.listMembers(household.id())).extracting(response -> response.user().id()).containsExactly(member);
    }

    @Test
    @DisplayName("останній учасник-власник виходить — дім і його дані видаляються з БД")
    void lastOwnerLeavingDeletesHousehold() {
        actAs(owner);
        HouseholdCreatedResponse household = householdService.createHousehold("Дача");
        householdService.createInvitationCode(household.id());
        flushAndClear();

        householdService.removeMember(household.id(), owner, false);
        flushAndClear();

        assertThat(entityManager.createNativeQuery("select count(*) from households where id = ?1")
                .setParameter(1, household.id()).getSingleResult()).isEqualTo(0L);
        assertThat(householdService.listHouseholdsOfUser(owner)).isEmpty();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void actAs(UUID userId) {
        UserPrincipal principal = new UserPrincipal(userId, userId + "@example.com", "User", null, true);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
