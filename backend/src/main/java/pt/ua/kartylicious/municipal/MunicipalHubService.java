package pt.ua.kartylicious.municipal;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.kartylicious.hubs.Hub;
import pt.ua.kartylicious.hubs.port.HubRepository;

@Service
public class MunicipalHubService {
  private final HubRepository hubs;

  public MunicipalHubService(HubRepository hubs) {
    this.hubs = hubs;
  }

  @Transactional(readOnly = true)
  public List<Hub> hubs() {
    return hubs.findAll();
  }

  @Transactional
  public Hub updateCapacity(String hubId, Integer capacity) {
    if (capacity == null || capacity < 1) {
      throw new MunicipalRulesExceptions.Invalid(MunicipalMessages.POSITIVE_VALUE);
    }
    var hub =
        hubs.lockHub(hubId)
            .orElseThrow(() -> new MunicipalRulesExceptions.Missing(MunicipalMessages.INVALID_HUB));
    if (capacity < hub.occupancy()) {
      throw new MunicipalRulesExceptions.Conflict(MunicipalMessages.CAPACITY_BELOW_OCCUPANCY);
    }
    var updated = new Hub(hub.id(), hub.name(), hub.address(), capacity, hub.karts());
    hubs.updateHub(updated);
    return updated;
  }
}
