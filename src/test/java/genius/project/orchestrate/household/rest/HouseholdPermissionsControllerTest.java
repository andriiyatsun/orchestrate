package genius.project.orchestrate.household.rest;

import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.MembershipPermission;

import genius.project.orchestrate.household.internal.HouseholdAccess;
import genius.project.orchestrate.household.internal.domain.Household;
import genius.project.orchestrate.household.internal.domain.Membership;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.WithUserPrincipal;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import genius.project.orchestrate.household.dto.HouseholdPermissionsResponse;
import genius.project.orchestrate.household.dto.HouseholdResponse;
import genius.project.orchestrate.household.dto.HouseholdCreatedResponse;
import genius.project.orchestrate.household.dto.MembershipResponse;
import genius.project.orchestrate.household.dto.InvitationCodeResponse;
import genius.project.orchestrate.household.dto.UserHouseholdResponse;
import genius.project.orchestrate.user.UserSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(HouseholdPermissionsController.class)
@Import({SecurityWebMvcTestConfiguration.class, HouseholdAccess.class})
class HouseholdPermissionsControllerTest {

    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID RESIDENT_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final String URL = "/api/v1/households/" + HOUSEHOLD_ID + "/members/permissions";

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private HouseholdService householdService;

    @MockitoBean
    private JwtValidatorService jwtValidatorService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    @DisplayName("Без токена — 401, метод контролера не викликається")
    void get_Anonymous_Returns401() throws Exception {
        mockMvc.perform(get(URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
        verify(householdService, never()).getPermissionsSummary(any());
    }

    @Test
    @WithUserPrincipal(
            id = "00000000-0000-0000-0000-000000000001",
            households = "44444444-4444-4444-4444-444444444444:MANAGE_MEMBERS")
    @DisplayName("Повертає зведення прав, яке формує сервіс")
    void get_ReturnsSummaryFromService() throws Exception {
        Instant now = Instant.now();
        when(householdService.getPermissionsSummary(HOUSEHOLD_ID)).thenReturn(HouseholdPermissionsResponse.from(
                new HouseholdResponse(HOUSEHOLD_ID, "Квартира", new UserSummary(OWNER_ID, "Owner"), now),
                List.of(new MembershipResponse(HOUSEHOLD_ID, new UserSummary(OWNER_ID, "Owner"), MembershipPermission.all(), now),
                        new MembershipResponse(HOUSEHOLD_ID, new UserSummary(RESIDENT_ID, "Resident"),
                                Set.of(MembershipPermission.CONFIRM_COMPLETIONS), now))));

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.householdId").value(HOUSEHOLD_ID.toString()))
                .andExpect(jsonPath("$.members.length()").value(2));
    }
}
