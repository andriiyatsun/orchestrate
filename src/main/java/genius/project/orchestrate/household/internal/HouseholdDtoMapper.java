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
import org.mapstruct.Mapper;

/**
 * Перетворення доменних об'єктів домогосподарства у відповіді API.
 * <p>Тривіальні відповіді генерує MapStruct; складена відповідь (створення дому разом із кодом
 * запрошення, а також ознака власника в {@link UserHouseholdResponse}) збирається вручну.
 * <p>Мапер живе в {@code internal}, бо відповіді формує сервіс, а не контролери.
 */
@Mapper(componentModel = "spring")
interface HouseholdDtoMapper {

    HouseholdResponse toResponse(Household household);

    InvitationCodeResponse toResponse(InvitationCode invitationCode);

    default MembershipResponse toResponse(Membership membership, String displayName) {
        return MembershipResponse.from(membership, displayName);
    }

    /** Відповідь на створення дому: сам дім і згенерований для нього код. */
    default HouseholdCreatedResponse toCreatedResponse(Household household, InvitationCode invitationCode) {
        return new HouseholdCreatedResponse(
                household.id(),
                household.name(),
                household.ownerId(),
                household.createdAt(),
                invitationCode.code(),
                invitationCode.expiresAt());
    }

    /** Дім очима користувача: ознаку власника виводимо з домену, а не з полів відповіді. */
    default UserHouseholdResponse toResponse(UserHousehold userHousehold) {
        return UserHouseholdResponse.from(userHousehold);
    }
}