package pt.ua.kartylicious.municipal;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/municipal/rules")
@PreAuthorize("hasRole('MUNICIPAL_WORKER')")
public class MunicipalRulesController {
  private final MunicipalRulesService rules;

  public MunicipalRulesController(MunicipalRulesService rules) {
    this.rules = rules;
  }

  @GetMapping
  public RuleResponse currentRule() {
    return new RuleResponse(rules.maximumReservationDurationMinutes(), null);
  }

  @PutMapping
  public RuleResponse updateRule(@RequestBody RuleRequest input) {
    var updated = rules.updateMaximumReservationDuration(input.minutes());
    return new RuleResponse(updated.maximumReservationDurationMinutes(), updated.message());
  }

  public record RuleRequest(JsonNode maximumReservationDurationMinutes) {
    Long minutes() {
      var value = maximumReservationDurationMinutes;
      return value != null && value.isIntegralNumber() && value.canConvertToLong()
          ? value.longValue()
          : null;
    }
  }

  public record RuleResponse(long maximumReservationDurationMinutes, String message) {
  }
}
