# Local performance evidence, 26 November 2026

The rebuilt working tree ran on an Ubuntu 26.04.1 host with an AMD Ryzen 7
7840HS, 16 logical CPUs and approximately 30 GiB RAM. The run used Docker
Engine 29.1.3, Compose 2.40.3, Java 21, PostgreSQL 16, Mosquitto 2 and k6
1.5.0 on the same host. The backend used its default rental rules, automatic
reservation expiry and the PostgreSQL-backed simulated payment gateway.
Each run used a fresh local project and synthetic accounts.

See the [workload and fixture definitions](README.md) for timing, dataset,
measurement boundaries and database safety. Reproduce from the repository root:

```sh
python3 -B performance/run.py all --output performance/results/reproduction
```

| SLO | Target | Local result | Status |
| --- | --- | --- | --- |
| SLO1 | Booking POST p95 <500 ms at 50 concurrent users | 10.27 ms p95 overall and 8.20 ms p95 for successful POSTs. Of 11,454 measured POSTs (190.9/s), 10,854 succeeded and 600 returned the expected conflict. Zero unexpected responses or timeouts. All 10,854 separate cancellation requests succeeded. | PASS |
| SLO2 | Processing lag <5 s at 10 readings/s | 599 published and 599 processed in 60.02 s (9.98/s at the configured 10/s). Mean 4.29 ms and highest sampled rolling maximum 27.45 ms. Zero broker/processing count difference, invalid payloads or logged transaction failures. | PASS |
| SLO3 | HTTP 5xx rate <1% at 50 concurrent users, excluding expected 4xx business rejections | The booking workload recorded 0/21,708 eligible responses with 5xx, excluding 600 expected conflicts. Booking POST and cancellation PATCH together sent 371.8 requests/s. Hub discovery recorded 0/23,500 with 5xx at 391.7 requests/s. Both workloads passed the threshold with zero network, authentication or other unexpected failures. Wider endpoint coverage under sustained peak load is **NOT VERIFIED**. | PARTIAL |
| SLO4 | p95 <300 ms per read endpoint at 50 concurrent users | Hub list 5.15 ms p95 and hub detail 4.58 ms p95. Each served 11,750 successful responses (195.8/s) with zero unexpected failures. | PASS |
| SLO5 | Zero double-bookings and capacity overflows with at least 20 simultaneous requests | Each 20-account burst had one HTTP 200 and 19 expected 409s. Dispatch offsets were within 1 ms of each target. Read-only SQL confirmed one active reservation and one authorization with zero overlapping pairs. Return occupancy reached 2/2, exactly one settlement was captured, and 19 rides and holds stayed active and uncharged. | PASS |
| SLO6 | Backend availability ≥99.5% during active deployment windows and correct BR15 evaluation against the configured fleet target ≥95% | Local health returned `UP` on 60/60 probes over 60.00 s (100%, zero failures). Deployment-window availability is **NOT VERIFIED**. No BR15 target configuration or SLA evaluation was found in the current application, so fleet evaluation is **NOT IMPLEMENTED**. | PARTIAL |

**KARTY-570 local recheck on 12 December 2026.** A disposable Compose deployment
of application revision `06881da177af637cc63cf169730e478aec62c643` returned HTTP 200
with `UP` on 60 of 60 probes over 60.00 seconds. The local sample passed the
99.5% threshold with zero slot overruns or network failures. The first run
returned 61 healthy responses but failed the exact-count check when k6
scheduled an extra probe at the window boundary. The rerun fixed the pacing
at 60 indexed one-second slots and kept the exact-count and availability gates.
[Aggregate health evidence](results/2026-12-12-local-health/health.json)

Deployment-window verification requires monitoring data from an authorized
deployment. BR15 boundary verification requires the fleet availability
implementation from KARTY-46, including its fleet-state rules and configured
target. The tested revision has no BR15 evaluator.

Telemetry maxima are sampled Micrometer rolling values rather than a
per-observation maximum reconstructed across the run. The SLO5 return test
uses trusted SQL arrival fixtures. The SLO2 run supplies separate evidence
from the live simulator and MQTT path.

The [full run JSON](results/2026-11-26/run.json) and its adjacent files
contain aggregate workload evidence. The initial booking run passed but k6
reported high metric cardinality from unique cancellation URLs. The runner
now omits URL and name tags for that workload. SLO1 and the booking portion
of SLO3 use the [fresh 50-user rerun](results/2026-11-26-booking-recheck/booking.json).

```sh
python3 -B performance/run.py booking --output performance/results/booking-reproduction
```

## KARTY-567 trip activity, 12 December 2026

The workload ran against application revision `c5404bb4fb19a74c3637dcc6878b0283e357951b`
on an Ubuntu 26.04.1 host with 16 logical CPUs. The disposable Compose stack
used Docker Engine 29.1.3, Compose 2.40.3, Java 21, PostgreSQL 16, Mosquitto 2
and k6 1.5.0. Fifty authenticated synthetic riders ran for 90 seconds
(90.20 seconds including request completion).

| Measurement | Result |
| --- | ---: |
| Total requests | 87,810 |
| Successful responses | 70,248 |
| Expected cross-user receipt rejections | 17,562 |
| Unexpected 4xx responses | 0 |
| HTTP 5xx responses | 0 |
| Network failures or timeouts | 0 |
| Eligible HTTP responses | 70,248 |
| SLO3 threshold | **PASS** (0.00% vs. <1%) |

This run covers active reservations, active ride estimates, completed trip history
and owner-scoped receipts. Ride starts and fare capture used the real API during
fixture preparation. The 50-user result covers the measured read workload.
The November evidence above covers its separately measured booking, cancellation
and discovery workloads.

[Aggregate k6 evidence](results/2026-12-12-trip-activity/trip-activity.json)
## KARTY-570 — Integrated SLO6 verification, 15 December 2026

Following the integration of KARTY-46 into main, SLO6 verification was repeated against the integrated application in an isolated Docker Compose environment.

### Backend availability

| Measurement | Result |
| --- | ---: |
| Observation window | 60 seconds |
| Successful health probes | 60/60 |
| Observed availability | 100% |
| Required availability | ≥99.5% |
| Mean response latency | 4.43 ms |
| p95 response latency | 5.05 ms |
| Maximum response latency | 6.64 ms |
| HTTP 5xx responses | 0 |
| Network failures | 0 |
| Probe overruns | 0 |
| Local availability result | PASS |

[Aggregate health evidence](results/2026-12-15-integrated-health-recheck/health.json)

### BR15 fleet availability compliance

The fleet availability evaluator introduced by KARTY-46 was verified against the integrated application.

| Test suite | Tests passed | Failures |
| --- | ---: | ---: |
| MunicipalBusinessKpiServiceTest | 14 | 0 |
| MunicipalBusinessKpiPersistenceIT | 10 | 0 |
| MunicipalSlaConfigurationIT | 1 | 0 |
| Total | 25 | 0 |

The tests validate fleet availability calculation, configurable SLA thresholds, boundary conditions, rounding behaviour, empty fleet handling and configuration persistence.

### Conclusion

The local backend availability threshold and BR15 evaluation tests passed. Availability across remote deployment windows remains unverified because no deployment monitoring history was available for this verification.

Overall SLO6 status: PARTIAL — local availability and BR15 evaluation verified; remote deployment availability not verified.
