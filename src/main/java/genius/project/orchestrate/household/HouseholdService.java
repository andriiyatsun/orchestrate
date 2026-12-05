package genius.project.orchestrate.household;

import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.household.dto.HouseholdCreatedResponse;
import genius.project.orchestrate.household.dto.HouseholdPermissionsResponse;
import genius.project.orchestrate.household.dto.HouseholdResponse;
import genius.project.orchestrate.household.dto.InvitationCodeResponse;
import genius.project.orchestrate.household.dto.MembershipResponse;
import genius.project.orchestrate.household.dto.UserHouseholdResponse;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Домогосподарства, учасники, права, код запрошення й передача власності.
 * <p>Сервіс повертає ті самі DTO, що й контролери: перетворення домену у відповідь виконується тут
 * ({@code HouseholdDtoMapper}), тому контролери лише повертають готові об'єкти.
 */
public interface HouseholdService extends HouseholdClient {

    /** Створює дім, членство власника з усіма правами і код запрошення в одній транзакції. */
    HouseholdCreatedResponse createHousehold(String name);

    HouseholdResponse getHousehold(UUID householdId);

    void deleteHousehold(UUID householdId);

    /** Перейменування: лише власник; назва перевіряється так само, як під час створення. */
    HouseholdResponse renameHousehold(UUID householdId, String name);

    HouseholdResponse transferOwnership(UUID householdId, UUID newOwnerUserId);

    List<MembershipResponse> listMembers(UUID householdId);

    MembershipResponse getMember(UUID householdId, UUID userId);

    HouseholdPermissionsResponse getPermissionsSummary(UUID householdId);

    /**
     * Вихід або видалення учасника.
     * <p>{@code deleteHousehold} враховується лише для власника, у якого є інші учасники: з прапорцем
     * дім видаляється, без нього — виникає {@code OWNER_MUST_TRANSFER_OWNERSHIP}.
     */
    void removeMember(UUID householdId, UUID userId, boolean deleteHousehold);

    MembershipResponse updatePermissions(UUID householdId, UUID userId, Set<MembershipPermission> permissions);

    InvitationCodeResponse createInvitationCode(UUID householdId);

    InvitationCodeResponse getInvitationCode(UUID householdId);

    void revokeInvitationCode(UUID householdId);

    MembershipResponse joinByInvitationCode(String code);

    List<UserHouseholdResponse> listHouseholdsOfUser(UUID userId);
}