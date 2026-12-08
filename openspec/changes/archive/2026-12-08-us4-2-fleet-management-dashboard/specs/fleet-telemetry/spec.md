# Spec Delta

## ADDED Requirements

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
