# maintenance-tickets Specification

## Purpose

Defines how authorized Service Operators complete assigned maintenance tickets and how ticket completion affects mini-kart availability, while preserving the fleet's safety constraints.

## Requirements

### Requirement: Assigned Service Operators can close maintenance tickets

The system SHALL allow only the Service Operator assigned to an assigned maintenance ticket to close it. A closure SHALL include a non-blank resolution description and record the ticket's completion date. The system SHALL reject attempts to close an already-closed ticket with the specified message.

#### Scenario: Responsible Service Operator closes an assigned ticket
- **WHEN** the Service Operator assigned to an assigned ticket submits a non-blank resolution description
- **THEN** the system changes the ticket status to `Closed`, stores the resolution description, and records its completion date

#### Scenario: Another Service Operator attempts to close the ticket
- **WHEN** a Service Operator who is not assigned to the ticket attempts to close it
- **THEN** the system rejects the operation and leaves the ticket unchanged

#### Scenario: Resolution description is missing
- **WHEN** the assigned Service Operator attempts to close a ticket without a resolution description
- **THEN** the system rejects the operation and displays `Resolution description is required.`

#### Scenario: Ticket is already closed
- **WHEN** a Service Operator attempts to close a ticket whose status is `Closed`
- **THEN** the system rejects the operation and displays `Maintenance ticket is already closed.`

### Requirement: Closing a ticket does not bypass mini-kart safety conditions

The system SHALL close a valid assigned ticket even when the mini-kart cannot yet return to service. It SHALL keep the mini-kart unavailable while another maintenance ticket or critical fault remains unresolved, or while its battery is below 20%.

#### Scenario: Another critical fault remains unresolved
- **WHEN** the assigned Service Operator closes a ticket while another critical fault or maintenance ticket remains unresolved for the mini-kart
- **THEN** the ticket is closed and the mini-kart remains unavailable for new reservations

#### Scenario: Battery is below the minimum
- **WHEN** the assigned Service Operator closes the final ticket while the mini-kart battery is below 20%
- **THEN** the ticket is closed and the mini-kart remains unavailable for new reservations

### Requirement: Mini-karts return to service only when all safety conditions are met

The system SHALL make a mini-kart available for new reservations after its final maintenance ticket is closed only when it has no unresolved critical faults, is active, and has a battery level of at least 20%. Otherwise, it SHALL remain unavailable in a state consistent with its remaining conditions.

#### Scenario: Final ticket closes and all safety conditions are satisfied
- **WHEN** the assigned Service Operator closes the final ticket for an active mini-kart with no unresolved critical faults and a battery level of at least 20%
- **THEN** the mini-kart becomes `Available` for new reservations

#### Scenario: Final ticket closes while the mini-kart is inactive
- **WHEN** the assigned Service Operator closes the final ticket while the mini-kart is inactive
- **THEN** the mini-kart remains unavailable for new reservations until it is safely activated

### Requirement: Show open maintenance ticket details on the operator dashboard
When open maintenance tickets are present, the maintenance section SHALL show each ticket's affected mini-kart, priority, assigned technician when present, and SLA deadline.

#### Scenario: Service Operator views open maintenance ticket details
- **GIVEN** I am logged in as a Service Operator and there are open maintenance tickets
- **WHEN** I access the maintenance section of the dashboard
- **THEN** I see the affected mini-karts, ticket priorities, assigned technicians, and SLA deadlines
