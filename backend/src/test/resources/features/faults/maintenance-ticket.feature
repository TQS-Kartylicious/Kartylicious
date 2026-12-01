@KARTY-51 @BR10
Feature: US2.4 Create and assign maintenance tickets
  BR10: A mini-kart with a reported critical fault must be blocked from new reservations and assigned a maintenance ticket. Critical faults block the vehicle; normal reports do not automatically block it.

  Background:
    Given I am signed in as a maintenance operator

  Scenario: Create a ticket with an open status and an SLA deadline
    When I create a maintenance ticket for an existing mini-kart with a valid problem description and priority,
    Then the system creates the ticket with an "Open" status and assigns an SLA deadline

  Scenario: Reject a ticket without a problem description
    Given I am creating a maintenance ticket,
    When I submit the form without a problem description,
    Then the system rejects the submission and displays "Problem description is required."

  Scenario: Assign an open ticket to a Service Operator technician
    Given an open maintenance ticket exists,
    When I assign it to a valid Service Operator acting as a technician,
    Then the system saves the assignment and displays "Maintenance ticket assigned successfully."

  Scenario: A critical ticket blocks reservations for its mini-kart
    Given a mini-kart is available for reservations,
    When I create a maintenance ticket marked as critical,
    Then the mini-kart becomes unavailable for new reservations and its status changes to "In Maintenance".
