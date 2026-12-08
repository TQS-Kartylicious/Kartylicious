@operator-fleet @KARTY-54
Feature: US4.2 Open maintenance tickets on the operator dashboard
  Service Operators see open maintenance tickets with the affected mini-karts,
  ticket priorities, assigned technicians, and SLA deadlines.

  Background:
    Given I am signed in as a fleet operator

  Scenario: Service Operator sees open maintenance ticket details
    Given the maintenance dashboard receives open maintenance tickets
    When the fleet dashboard is ready
    Then the maintenance section shows the affected mini-karts, priorities, assigned technicians and SLA deadlines
