# fleet-telemetry Specification

## Purpose

Keeps the operator fleet view and reservation eligibility aligned with the latest valid telemetry for each registered mini-kart. Critical faults and low battery must prevent unsafe new reservations.

## Requirements

### Requirement: Apply valid telemetry to registered mini-karts
The system SHALL update a registered mini-kart's battery level, lock state, and reported location when it receives valid telemetry for that kart.

#### Scenario: Valid telemetry updates fleet state
- **GIVEN** a registered mini-kart is connected to the fleet telemetry simulator
- **WHEN** the simulator sends valid telemetry data
- **THEN** the system updates the mini-kart's battery level, lock state, and reported location

#### Scenario: Reported lock state changes
- **GIVEN** a mini-kart has a known lock state
- **WHEN** the simulator reports a different lock state
- **THEN** the system updates the recorded lock state accordingly

### Requirement: Critical telemetry faults create maintenance work and block reservations
The system SHALL record a critical telemetry fault, create a maintenance ticket, and make the mini-kart unavailable for new reservations. A later healthy reading SHALL NOT clear a recorded critical fault.

#### Scenario: Critical fault is reported
- **GIVEN** a mini-kart has no reported faults
- **WHEN** the simulator sends a critical fault event
- **THEN** the system records the fault, marks the mini-kart unavailable for new reservations, and creates a maintenance ticket

### Requirement: Reject and log telemetry for unregistered mini-karts
The system SHALL reject telemetry for an unregistered mini-kart, log its identifier, and leave registered mini-kart information unchanged.

#### Scenario: Unknown mini-kart telemetry is received
- **GIVEN** the simulator sends telemetry for an unregistered mini-kart
- **WHEN** the system receives the data
- **THEN** the system rejects the update, logs the unknown vehicle identifier, and does not modify registered mini-karts

### Requirement: Block reservations when telemetry reports insufficient battery
The system SHALL update battery telemetry below 20% and prevent new reservations for that mini-kart. A mini-kart with at least 20% battery may be reserved only when all other BR1 conditions are met.

#### Scenario: Battery drops below the reservation minimum
- **GIVEN** a mini-kart is available with 35% battery
- **WHEN** the simulator reports its battery level has dropped to 15%
- **THEN** the system updates its battery level and prevents new reservations

#### Scenario: Battery boundary follows BR1
- **GIVEN** all other BR1 reservation conditions are met
- **WHEN** a mini-kart has 19% battery
- **THEN** the system rejects a new reservation
- **WHEN** a mini-kart has 20% battery
- **THEN** the system accepts a new reservation

### Requirement: Ignore older telemetry events
The system SHALL ignore telemetry whose timestamp is older than the latest applied event for that mini-kart, without overwriting newer vehicle information.

#### Scenario: Older telemetry arrives after a newer update
- **GIVEN** a mini-kart has a previously recorded telemetry update
- **WHEN** the system receives an older telemetry event for the same mini-kart
- **THEN** the system does not overwrite its newer vehicle information

### Requirement: Show current telemetry in the operator fleet view
The operator fleet view SHALL show the latest applied battery level, lock state, reported location, and fault state for each mini-kart when the view is loaded.

#### Scenario: Operator reloads the fleet view after telemetry is applied
- **GIVEN** telemetry has updated a registered mini-kart
- **WHEN** an authorized Service Operator loads the fleet view
- **THEN** the view shows the mini-kart's current battery level, lock state, reported location, and fault state

### Requirement: Show a registered-fleet overview to Service Operators
The fleet dashboard SHALL show the total number of registered mini-karts and a count for each current status. The status counts SHALL sum to the registered total.

#### Scenario: Service Operator sees the registered-fleet total and status breakdown
- **GIVEN** I am logged in as a Service Operator and registered mini-karts have multiple current statuses
- **WHEN** I open the fleet management dashboard
- **THEN** I see the total number of registered mini-karts and a breakdown of their current statuses

### Requirement: Show operational mini-kart details in the vehicle list
The vehicle list SHALL show each operational mini-kart's identifier, assigned hub, battery level, and availability status. Availability SHALL use the eligibility value provided by the backend.

#### Scenario: Service Operator views vehicle details
- **GIVEN** the fleet contains registered operational mini-karts
- **WHEN** I access the vehicle list
- **THEN** I see each mini-kart's identifier, assigned hub, battery level, and availability status

### Requirement: Explain an empty registered fleet
When no mini-karts are registered, the fleet dashboard SHALL display `No mini-karts registered` and show zero vehicles in the fleet overview.

#### Scenario: No mini-karts are registered
- **GIVEN** no mini-karts are registered in the system
- **WHEN** I open the fleet management dashboard
- **THEN** the system displays `No mini-karts registered` and shows zero vehicles in the fleet overview
