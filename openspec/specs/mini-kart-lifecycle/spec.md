# mini-kart-lifecycle Specification

## Purpose

Defines the permanent retirement lifecycle for mini-karts, including operator authorization, fleet assignment, retirement reasons, and prevention of future service use.

## Requirements

### Requirement: Authorized operators can retire eligible mini-karts
The system SHALL allow a Service Operator to retire a mini-kart in `Available`, `Inactive`, `Low Battery`, or `In Maintenance` status when a non-blank retirement reason is provided. Retirement SHALL persist the reason, set the status to `Retired`, make the kart inactive, remove its hub assignment, and exclude it from hub occupancy. Retired karts SHALL remain visible in a separate operator fleet list.

#### Scenario: Retire a mini-kart from an eligible status
- **WHEN** a Service Operator confirms retirement of a mini-kart in `Available`, `Inactive`, `Low Battery`, or `In Maintenance` with a retirement reason
- **THEN** the system marks it `Retired`, persists the reason, deactivates it, unassigns it from its hub, removes it from hub occupancy, and shows it in the retired fleet list

#### Scenario: A non-operator attempts to retire a mini-kart
- **WHEN** a user without the Service Operator role attempts to retire a mini-kart
- **THEN** the system denies the operation and leaves the mini-kart unchanged

### Requirement: Retirement rejects mini-karts that are reserved or in use
The system SHALL reject retirement while a mini-kart is `Reserved` or `In Use` and SHALL leave its state and hub assignment unchanged.

#### Scenario: Retiring a reserved mini-kart
- **WHEN** a Service Operator attempts to retire a mini-kart in `Reserved` status
- **THEN** the system rejects the operation with `Cannot retire a mini-kart that is currently reserved or in use.`

#### Scenario: Retiring a mini-kart in use
- **WHEN** a Service Operator attempts to retire a mini-kart in `In Use` status
- **THEN** the system rejects the operation with `Cannot retire a mini-kart that is currently reserved or in use.`

### Requirement: Retirement requires a reason and cannot be repeated
The system SHALL reject retirement without a non-blank reason and SHALL reject attempts to retire an already-retired mini-kart without changing its state or recorded reason.

#### Scenario: Retirement reason is missing
- **WHEN** a Service Operator submits a retirement request without a reason or with a blank reason
- **THEN** the system rejects the operation with `Retirement reason is required.`

#### Scenario: Mini-kart is already retired
- **WHEN** a Service Operator attempts to retire a mini-kart whose status is `Retired`
- **THEN** the system rejects the operation with `Mini-kart is already retired.` and leaves it unchanged

### Requirement: Retired mini-karts never return to service
The system SHALL prevent a retired mini-kart from being booked, started, activated, or returned to a non-retired lifecycle status by later telemetry, reservation, or maintenance events.

#### Scenario: Booking or activating a retired mini-kart
- **WHEN** an end user attempts to book or start a retired mini-kart, or a Service Operator attempts to activate it
- **THEN** the system rejects the service operation and keeps the mini-kart `Retired`

#### Scenario: Maintenance completes after retirement
- **WHEN** the final maintenance ticket for a retired mini-kart is closed
- **THEN** the system keeps the mini-kart `Retired` and inactive
