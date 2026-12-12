package pt.ua.kartylicious.municipal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.kartylicious.hubs.Hub;
import pt.ua.kartylicious.hubs.Kart;
import pt.ua.kartylicious.hubs.KartStatus;
import pt.ua.kartylicious.hubs.port.HubRepository;

@ExtendWith(MockitoExtension.class)
class MunicipalHubServiceTest {

  @Mock private HubRepository repository;

  private MunicipalHubService service;

  @BeforeEach
  void setUp() {
    service = new MunicipalHubService(repository);
  }

  @Test
  @Requirement({"KARTY-44", "BR6"})
  void acceptsACapacityEqualToTheCurrentOccupancy() {
    var hub = hub(5, 2);
    when(repository.lockHub(hub.id())).thenReturn(Optional.of(hub));

    var updated = service.updateCapacity(hub.id(), 2);

    assertThat(updated.capacity()).isEqualTo(2);
    assertThat(updated.occupancy()).isEqualTo(2);
    verify(repository).updateHub(any(Hub.class));
  }

  @Test
  @Requirement({"KARTY-44", "BR6"})
  void rejectsACapacityBelowTheCurrentOccupancyWithTheRequiredMessage() {
    var hub = hub(5, 3);
    when(repository.lockHub(hub.id())).thenReturn(Optional.of(hub));

    assertThatThrownBy(() -> service.updateCapacity(hub.id(), 2))
        .isInstanceOf(MunicipalRulesExceptions.Conflict.class)
        .hasMessage("Capacity cannot be lower than the number of karts currently parked.");

    verify(repository, never()).updateHub(any(Hub.class));
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(ints = {-1, 0})
  @Requirement({"KARTY-44", "BR6"})
  void rejectsNonPositiveCapacities(Integer capacity) {
    assertThatThrownBy(() -> service.updateCapacity("hub", capacity))
        .isInstanceOf(MunicipalRulesExceptions.Invalid.class)
        .hasMessage("The value must be a positive number.");

    verifyNoInteractions(repository);
  }

  @Test
  @Requirement("KARTY-44")
  void reportsAnUnknownHub() {
    when(repository.lockHub("missing")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.updateCapacity("missing", 2))
        .isInstanceOf(MunicipalRulesExceptions.Missing.class)
        .hasMessage("Invalid hub.");
  }

  @Test
  @Requirement("KARTY-44")
  void reusesTheHubOccupancyDefinitionWhenListingHubs() {
    var hub = hub(4, 3);
    when(repository.findAll()).thenReturn(List.of(hub));

    assertThat(service.hubs()).containsExactly(hub);
    assertThat(service.hubs().getFirst().occupancy()).isEqualTo(3);
  }

  private Hub hub(int capacity, int occupiedKarts) {
    var karts =
        java.util.stream.IntStream.range(0, occupiedKarts)
            .mapToObj(
                index ->
                    new Kart(
                        "K-" + index,
                        "Mini-kart " + index,
                        80,
                        KartStatus.AVAILABLE,
                        true,
                        false))
            .toList();
    return new Hub("hub", "Central Hub", "Main Street", capacity, karts);
  }
}
