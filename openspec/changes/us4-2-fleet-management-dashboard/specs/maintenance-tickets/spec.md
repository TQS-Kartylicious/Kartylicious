# Spec Delta

## ADDED Requirements

### Requirement: Show unresolved maintenance tickets on the operator dashboard
The maintenance section SHALL show `Open` and `Assigned` tickets, excluding `Closed` tickets. Each listed ticket SHALL show its mini-kart, priority, and SLA deadline; an assigned ticket SHALL also show its assigned technician.

#### Scenario: Operator views unresolved ticket details
- **GIVEN** maintenance tickets include `Open`, `Assigned`, and `Closed` tickets
- **WHEN** an authorized Service Operator opens the maintenance section
- **THEN** the section shows the `Open` and `Assigned` tickets with their mini-kart, priority, and SLA deadline, shows the assigned technician for the `Assigned` ticket, and omits the `Closed` ticket
