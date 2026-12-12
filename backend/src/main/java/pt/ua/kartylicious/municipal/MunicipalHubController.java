package pt.ua.kartylicious.municipal;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.kartylicious.hubs.Hub;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/municipal/hubs")
@PreAuthorize("hasRole('MUNICIPAL_WORKER')")
public class MunicipalHubController {
  private final MunicipalHubService hubs;

  public MunicipalHubController(MunicipalHubService hubs) {
    this.hubs = hubs;
  }

  @GetMapping
  public List<HubCapacityResponse> hubs() {
    return hubs.hubs().stream().map(hub -> HubCapacityResponse.from(hub, null)).toList();
  }

  @PutMapping("/{hubId}/capacity")
  public HubCapacityResponse updateCapacity(
      @PathVariable String hubId, @RequestBody CapacityRequest input) {
    var updated = hubs.updateCapacity(hubId, input.integerCapacity());
    return HubCapacityResponse.from(updated, "Capacity updated.");
  }

  public record CapacityRequest(JsonNode capacity) {
    Integer integerCapacity() {
      return capacity != null && capacity.isIntegralNumber() && capacity.canConvertToInt()
          ? capacity.intValue()
          : null;
    }
  }

  public record HubCapacityResponse(
      String id, String name, String address, int capacity, long occupancy, String message) {
    static HubCapacityResponse from(Hub hub, String message) {
      return new HubCapacityResponse(
          hub.id(), hub.name(), hub.address(), hub.capacity(), hub.occupancy(), message);
    }
  }
}
