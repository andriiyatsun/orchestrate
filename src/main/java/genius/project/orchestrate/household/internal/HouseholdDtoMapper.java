package genius.project.orchestrate.household.internal;

import genius.project.orchestrate.household.dto.HouseholdCreatedResponse;
import genius.project.orchestrate.household.dto.HouseholdResponse;
import genius.project.orchestrate.household.dto.InvitationCodeResponse;
import genius.project.orchestrate.household.dto.MembershipResponse;
import genius.project.orchestrate.household.dto.UserHouseholdResponse;
import genius.project.orchestrate.household.internal.domain.Household;
import genius.project.orchestrate.household.internal.domain.InvitationCode;
import genius.project.orchestrate.household.internal.domain.Membership;
import genius.project.orchestrate.household.internal.domain.UserHousehold;
import genius.project.orchestrate.user.UserSummary;
import org.mapstruct.Mapper;

import java.util.Map;
import java.util.UUID;

/**
 * Перетворення доменних об'єктів домогосподарства у відповіді API.
 * <p>Імена користувачів сервіс читає пакетно з модуля {@code user} і передає сюди готовою мапою.
 * <p>Мапер живе в {@code internal}, бо відповіді формує сервіс, а не контролери.
 */
@Mapper(componentModel = "spring")
interface HouseholdDtoMapper {

    default HouseholdResponse toResponse(Household household, Map<UUID, String> displayNames) {
        return HouseholdResponse.from(household, displayNames);
    }

    default InvitationCodeResponse toResponse(InvitationCode invitationCode, Map<UUID, String> displayNames) {
        return InvitationCodeResponse.from(invitationCode, displayNames);
    }

    default MembershipResponse toResponse(Membership membership, Map<UUID, String> displayNames) {
        return MembershipResponse.from(membership, displayNames);
    }

    default HouseholdCreatedResponse toCreatedResponse(Household household, InvitationCode invitationCode,
                                                       Map<UUID, String> displayNames) {
        return new HouseholdCreatedResponse(
                household.id(),
                household.name(),
                UserSummary.of(household.ownerId(), displayNames),
                household.createdAt(),
                invitationCode.code(),
                invitationCode.expiresAt());
    }

    default UserHouseholdResponse toResponse(UserHousehold userHousehold) {
        return UserHouseholdResponse.from(userHousehold);
    }
}
