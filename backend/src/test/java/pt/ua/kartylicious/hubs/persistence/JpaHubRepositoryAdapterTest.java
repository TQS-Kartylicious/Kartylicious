package pt.ua.kartylicious.hubs.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.kartylicious.hubs.Hub;
import pt.ua.kartylicious.hubs.Kart;
import pt.ua.kartylicious.hubs.KartReservationResult;
import pt.ua.kartylicious.hubs.KartStatus;

@ExtendWith(MockitoExtension.class)
class JpaHubRepositoryAdapterTest {
  @Mock private SpringDataHubRepository repository;
  @Mock private EntityManager entities;
  private JpaHubRepositoryAdapter adapter;

  @BeforeEach
  void setUp() {
    adapter = new JpaHubRepositoryAdapter(repository, entities);
  }

  @Test
  @Requirement("KARTY-48")
  void insertingHubPersistsTheHubAndItsKartDetails() {
    var hub = new Hub(
        "hub-1", "Central Square", "Main Street", 3,
        List.of(new Kart("kart-1", "Blue kart", 80, KartStatus.AVAILABLE, true, false)));

    adapter.insertHub(hub);

    var persisted = ArgumentCaptor.forClass(JpaHubEntity.class);
    verify(entities).persist(persisted.capture());
    assertThat(persisted.getValue().toHub()).isEqualTo(hub);
  }

  @Test
  @Requirement("KARTY-48")
  void updatingHubChangesTheManagedEntityDetails() {
    var hub = new Hub("hub-1", "New name", "New address", 2, List.of());
    var managed = org.mockito.Mockito.mock(JpaHubEntity.class);
    when(entities.find(JpaHubEntity.class, hub.id())).thenReturn(managed);

    adapter.updateHub(hub);

    verify(managed).updateDetails(hub);
  }

  @Test
  @Requirement("KARTY-49")
  void insertingKartPersistsItAgainstTheReferencedHubAndFlushes() {
    var hubReference = org.mockito.Mockito.mock(JpaHubEntity.class);
    when(entities.getReference(JpaHubEntity.class, "hub-1")).thenReturn(hubReference);
    var kart = new Kart("kart-1", "Blue kart", 0, KartStatus.INACTIVE, false, false);

    adapter.insertKart("hub-1", kart);

    var persisted = ArgumentCaptor.forClass(JpaKartEntity.class);
    verify(entities).persist(persisted.capture());
    assertThat(persisted.getValue().toKart()).isEqualTo(kart);
    verify(entities).flush();
  }

  @Test
  @Requirement("KARTY-49")
  void kartExistenceUsesThePersistenceContext() {
    when(entities.find(JpaKartEntity.class, "kart-1")).thenReturn(null);

    assertThat(adapter.kartExists("kart-1")).isFalse();
    when(entities.find(JpaKartEntity.class, "kart-1"))
        .thenReturn(org.mockito.Mockito.mock(JpaKartEntity.class));
    assertThat(adapter.kartExists("kart-1")).isTrue();
    verify(entities, times(2)).find(JpaKartEntity.class, "kart-1");
  }

  @Test
  @Requirement({"KARTY-47", "BR12", "BR14"})
  void differentiatesAnInUseRaceFromLowBatteryIneligibilityWhenReserving() {
    var inUse =
        new JpaKartEntity(
            new Kart("kart-1", "Blue kart", 80, KartStatus.IN_USE, true, false), null);
    when(repository.lockKart("hub-1", "kart-1")).thenReturn(java.util.Optional.of(inUse));

    assertThat(adapter.reserveKart("hub-1", "kart-1"))
        .isEqualTo(KartReservationResult.IN_USE);

    var lowBattery =
        new JpaKartEntity(
            new Kart("kart-1", "Blue kart", 19, KartStatus.LOW_BATTERY, true, false), null);
    when(repository.lockKart("hub-1", "kart-1")).thenReturn(java.util.Optional.of(lowBattery));

    assertThat(adapter.reserveKart("hub-1", "kart-1"))
        .isEqualTo(KartReservationResult.UNAVAILABLE);
  }
}
