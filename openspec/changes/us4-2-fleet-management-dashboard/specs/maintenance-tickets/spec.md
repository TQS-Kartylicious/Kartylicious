# Spec Delta

## ADDED Requirements

### Requirement: Show open maintenance ticket details on the operator dashboard
When open maintenance tickets are present, the maintenance section SHALL show each ticket's affected mini-kart, priority, assigned technician when present, and SLA deadline.

#### Scenario: Service Operator views open maintenance ticket details
- **GIVEN** I am logged in as a Service Operator and there are open maintenance tickets
- **WHEN** I access the maintenance section of the dashboard
- **THEN** I see the affected mini-karts, ticket priorities, assigned technicians, and SLA deadlines
