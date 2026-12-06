package genius.project.orchestrate.user.internal.security;

import genius.project.orchestrate.user.UserRole;
import genius.project.orchestrate.user.internal.persistence.SpringDataUserRepository;
import genius.project.orchestrate.user.internal.persistence.UserEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class DevAdminRoleAssignmentTest {

    private final SpringDataUserRepository repository = mock(SpringDataUserRepository.class);
    private final DevAdminRoleAssignment assignment = new DevAdminRoleAssignment(repository);

    @Test
    @DisplayName("dev-адміністратор отримує роль ADMIN через репозиторій користувачів")
    void promotesDevAdmin() {
        UserEntity devAdmin = new UserEntity(UUID.randomUUID(), "Dev Admin",
                DevAdminRoleAssignment.DEV_ADMIN_EMAIL, Instant.now(), "$argon2id$x", UserRole.USER);
        when(repository.findByEmail(DevAdminRoleAssignment.DEV_ADMIN_EMAIL)).thenReturn(Optional.of(devAdmin));

        assignment.assignAdminRole();

        assertThat(devAdmin.getRole()).isEqualTo(UserRole.ADMIN);
    }

    @Test
    @DisplayName("без dev-адміністратора нічого не змінюється")
    void missingDevAdmin_NoChange() {
        when(repository.findByEmail(DevAdminRoleAssignment.DEV_ADMIN_EMAIL)).thenReturn(Optional.empty());

        assignment.assignAdminRole();

        verify(repository).findByEmail(DevAdminRoleAssignment.DEV_ADMIN_EMAIL);
        verifyNoMoreInteractions(repository);
    }
}
