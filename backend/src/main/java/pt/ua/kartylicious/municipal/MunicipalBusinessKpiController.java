package pt.ua.kartylicious.municipal;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/municipal/business-kpis")
@PreAuthorize("hasRole('MUNICIPAL_WORKER')")
public class MunicipalBusinessKpiController {
  private final MunicipalBusinessKpiService kpis;

  public MunicipalBusinessKpiController(MunicipalBusinessKpiService kpis) {
    this.kpis = kpis;
  }

  @GetMapping
  public BusinessKpis businessKpis(
      @RequestParam(required = false) String startDate,
      @RequestParam(required = false) String endDate) {
    return kpis.businessKpis(parse(startDate), parse(endDate));
  }

  private LocalDate parse(String value) {
    if (value == null || value.isBlank()) {
      throw new MunicipalRulesExceptions.Invalid(MunicipalMessages.DATES_REQUIRED);
    }
    try {
      return LocalDate.parse(value);
    } catch (DateTimeParseException invalidDate) {
      throw new MunicipalRulesExceptions.Invalid(MunicipalMessages.INVALID_DATE);
    }
  }
}
