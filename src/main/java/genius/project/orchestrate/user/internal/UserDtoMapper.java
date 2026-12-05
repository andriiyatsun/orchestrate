package genius.project.orchestrate.user.internal;

import genius.project.orchestrate.user.dto.UserResponse;
import genius.project.orchestrate.user.internal.domain.User;
import org.mapstruct.Mapper;

/** Перетворення доменного профілю у відповідь API; мапер живе в {@code internal}. */
@Mapper(componentModel = "spring")
interface UserDtoMapper {

    UserResponse toResponse(User user);
}