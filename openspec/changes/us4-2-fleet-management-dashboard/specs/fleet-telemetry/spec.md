# Spec Delta

## ADDED Requirements

### Requirement: Show a registered-fleet overview to Service Operators
The fleet dashboard SHALL show the total number of registered mini-karts and a count for each current status. The total and status counts SHALL include retired mini-karts, and the status counts SHALL sum to the total.

#### Scenario: Dashboard summarizes registered mini-karts by status
- **GIVEN** registered mini-karts have multiple current statuses, including a retired mini-kart
- **WHEN** an authorized Service Operator opens the fleet dashboard
- **THEN** the dashboard shows the registered total and counts by status, including the retired mini-kart in both the total and the `Retired` count

### Requirement: Show operational mini-kart details in the vehicle list
The fleet dashboard SHALL show each non-retired mini-kart's identifier, assigned hub, battery level, and availability status.

#### Scenario: Operator views registered operational mini-karts
- **GIVEN** the fleet contains non-retired mini-karts assigned to hubs
- **WHEN** an authorized Service Operator opens the vehicle list
- **THEN** each mini-kart is shown with its identifier, assigned hub, battery level, and availability status

### Requirement: Explain an empty registered fleet
When no mini-karts are registered, the fleet dashboard SHALL show `No mini-karts registered` and a fleet total of zero.

#### Scenario: No mini-karts are registered
- **GIVEN** the system has no registered mini-karts
- **WHEN** an authorized Service Operator opens the fleet dashboard
- **THEN** the dashboard shows `No mini-karts registered` and shows zero vehicles in the fleet overview
