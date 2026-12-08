# Proposal

## Why

Service Operators currently see mini-karts grouped under hubs and maintenance tickets in separate operational sections, but the dashboard does not summarize fleet size or status. An at-a-glance overview and a focused unresolved-ticket view will help operators find vehicles requiring attention without changing the existing safety rules.

## What Changes

- Add a fleet overview with the total number of registered mini-karts and counts by current status, including retired mini-karts.
- Present operational mini-karts with their identifier, assigned hub, battery level, and availability status, and provide the specified zero-vehicle message when no mini-karts are registered.
- Focus the dashboard maintenance list on unresolved tickets (`Open` and `Assigned`), showing the affected mini-kart, priority, assigned technician when present, and SLA deadline.
- Keep retired mini-karts in their separate list while including them in fleet totals and the `Retired` status count.

## Capabilities

### New Capabilities

### Modified Capabilities

- `fleet-telemetry`: Extend the operator fleet view with fleet totals, status counts, vehicle-list details, and the empty-fleet state.
- `maintenance-tickets`: Specify the operator dashboard view of unresolved tickets and their maintenance details.

## Impact

- Affects the Service Operator dashboard and its fleet and maintenance presentation.
- Uses existing operator-protected fleet and maintenance data; no change to booking eligibility, telemetry processing, critical-fault handling, or maintenance safety rules is intended.
- Relevant existing data sources are the operator hub and retired-kart endpoints, maintenance-ticket endpoint, and technician list.
