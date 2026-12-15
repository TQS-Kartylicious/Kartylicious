package pt.ua.kartylicious.municipal;

import java.time.LocalDate;

/**
 * Business indicators for the selected inclusive UTC date period.
 *
 * <p>A null metric means that there is no qualifying data for it. When {@code hasData} is false,
 * neither rides nor maintenance tickets exist in the period and {@code message} contains the empty
 * state text.
 */
public record BusinessKpis(
    LocalDate startDate,
    LocalDate endDate,
    boolean hasData,
    String message,
    Double utilizationPercent,
    Double usesPerDay,
    Double averageRepairTimeHours,
    Double availabilityPercent,
    long slaTargetPercent,
    boolean slaMet,
    long fleetSize,
    long availableKarts) {}
