# Proposal

## Why

Service Operators need an at-a-glance view of fleet size and status, vehicle details, and open maintenance work so they can monitor the fleet from one dashboard.

## What Changes

- Show the total number of registered mini-karts and a breakdown by current status.
- Show each mini-kart in the vehicle list with its identifier, assigned hub, battery level, and availability status.
- Show `No mini-karts registered` and a zero total when no mini-karts are registered.
- Show open maintenance tickets with their affected mini-kart, priority, assigned technician, and SLA deadline.

## Capabilities

### New Capabilities

### Modified Capabilities

- `fleet-telemetry`: Specify the operator dashboard fleet total, status breakdown, vehicle details, and empty-fleet state.
- `maintenance-tickets`: Specify the maintenance details shown for open tickets on the operator dashboard.

## Impact

- Affects the Service Operator dashboard and its fleet and maintenance presentation.
- Uses existing operator-protected fleet and maintenance data; no change to booking eligibility, telemetry processing, critical-fault handling, or maintenance safety rules is intended.
- Uses the existing operator fleet, maintenance-ticket, and technician data sources.
