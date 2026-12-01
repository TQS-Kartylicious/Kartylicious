package pt.ua.kartylicious.registration.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;

@ExtendWith(MockitoExtension.class)
class JpaUserAccountRepositoryAdapterTest {
  private static final UUID USER_ID = UUID.randomUUID();
  @Mock private SpringDataUserAccountRepository repository;
  private JpaUserAccountRepositoryAdapter adapter;

  @BeforeEach
  void setUp() {
    adapter = new JpaUserAccountRepositoryAdapter(repository);
  }

  @Test
  @Requirement("KARTY-27")
  void mapsRepositoryLookupsAndAdministratorCounts() {
    var entity = accountEntity(true);
    when(repository.existsByEmail("operator@example.test")).thenReturn(true);
    when(repository.existsByUsername("operator")).thenReturn(true);
    when(repository.findByEmail("operator@example.test")).thenReturn(Optional.of(entity));
    when(repository.findById(USER_ID)).thenReturn(Optional.of(entity));
    when(repository.lockById(USER_ID)).thenReturn(Optional.of(entity));
    when(repository.findAllByOrderByUsernameAsc()).thenReturn(List.of(entity));
    when(repository.findAllByRoleAndActiveTrueOrderByUsernameAsc(UserRole.OPERATOR))
        .thenReturn(List.of(entity));
    when(repository.countByRoleAndActive(UserRole.ADMIN, true)).thenReturn(2L);
    when(repository.countByRole(UserRole.ADMIN)).thenReturn(3L);
    when(repository.lockActiveAdmins()).thenReturn(List.of(accountEntity(true, UserRole.ADMIN)));

    assertThat(adapter.existsByEmail("operator@example.test")).isTrue();
    assertThat(adapter.existsByUsername("operator")).isTrue();
    assertThat(adapter.findByEmail("operator@example.test")).contains(account(true));
    assertThat(adapter.findById(USER_ID)).contains(account(true));
    assertThat(adapter.lockById(USER_ID)).contains(account(true));
    assertThat(adapter.findAllOrderedByUsername()).containsExactly(account(true));
    assertThat(adapter.findActiveByRole(UserRole.OPERATOR)).containsExactly(account(true));
    assertThat(adapter.countActiveAdmins()).isEqualTo(2);
    assertThat(adapter.countAdmins()).isEqualTo(3);
    assertThat(adapter.lockActiveAdmins()).containsExactly(account(true, UserRole.ADMIN));
  }

  @Test
  @Requirement("KARTY-27")
  void savesInactiveAccountFieldsAndReturnsThePersistedAccount() {
    var account = account(false);
    when(repository.save(org.mockito.ArgumentMatchers.any(JpaUserAccountEntity.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    assertThat(adapter.save(account)).isEqualTo(account);

    var saved = ArgumentCaptor.forClass(JpaUserAccountEntity.class);
    verify(repository).save(saved.capture());
    assertThat(saved.getValue().getId()).isEqualTo(USER_ID);
    assertThat(saved.getValue().getRole()).isEqualTo(UserRole.OPERATOR);
    assertThat(saved.getValue().isActive()).isFalse();
  }

  private JpaUserAccountEntity accountEntity(boolean active) {
    return accountEntity(active, UserRole.OPERATOR);
  }

  private JpaUserAccountEntity accountEntity(boolean active, UserRole role) {
    return new JpaUserAccountEntity(
        USER_ID, "operator", "operator@example.test", "encoded-password", role, active);
  }

  private UserAccount account(boolean active) {
    return account(active, UserRole.OPERATOR);
  }

  private UserAccount account(boolean active, UserRole role) {
    return new UserAccount(
        USER_ID, "operator", "operator@example.test", "encoded-password", role, active);
  }
}
