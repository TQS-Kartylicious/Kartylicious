package pt.ua.kartylicious.hubs.port;

import java.util.List;
import java.util.Optional;
import pt.ua.kartylicious.hubs.Hub;
import pt.ua.kartylicious.hubs.Kart;
import pt.ua.kartylicious.hubs.KartReservationResult;
import pt.ua.kartylicious.hubs.KartStatus;
import pt.ua.kartylicious.hubs.TelemetryObservation;
import pt.ua.kartylicious.hubs.TelemetryRecordResult;

public interface HubRepository {
  List<Hub> findAll();

  List<Kart> findRetiredKarts();

  /** Returns every mini-kart that has not been retired, including unassigned ones. */
  List<Kart> findNonRetiredKarts();

  Optional<Hub> findById(String id);

  boolean hubExists(String id);

  Optional<Hub> lockHub(String hubId);

  void insertHub(Hub hub);

  /** The caller holds the hub lock. */
  void updateHub(Hub hub);

  boolean kartExists(String kartId);

  /** The caller holds the hub lock. */
  void insertKart(String hubId, Kart kart);

  Optional<Kart> lockKart(String hubId, String kartId);

  Optional<Kart> lockKartById(String kartId);

  /** The caller holds the kart lock. */
  void updateKartAvailability(String kartId, boolean active, KartStatus status);

  /** The caller holds the kart lock. Retires the kart and clears its physical hub assignment. */
  void retireKart(String kartId, String reason);

  KartReservationResult reserveKart(String hubId, String kartId);

  boolean reconcileReservedKart(String kartId, boolean hasReservation);

  boolean reportCriticalFault(String kartId);

  boolean completeMaintenance(String kartId);

  /** The caller holds the kart lock. */
  TelemetryRecordResult recordTelemetry(TelemetryObservation observation, boolean hasReservation);

  boolean startKart(String hubId, String kartId, KartStatus expectedStatus);

  boolean markKartLowBattery(String hubId, String kartId);

  boolean parkKartAtHub(String hubId, String kartId, KartStatus status);
}
