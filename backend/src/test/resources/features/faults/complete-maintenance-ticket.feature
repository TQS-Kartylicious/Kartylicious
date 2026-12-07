@KARTY-52 @BR10 @BR11 @BR12
Feature: US2.5 Complete maintenance tasks
  BR10: Critical faults keep a mini-kart blocked until its maintenance work is complete.
  BR11: A released mini-kart must be active and have enough battery before it can be reserved.
  BR12: Maintenance work is recorded against the assigned operator and completed ticket.

  Background:
    Given I am signed in as a maintenance operator

  Scenario: A logged-in Service Operator completes an assigned maintenance ticket with a resolution
    Given an assigned maintenance ticket exists for the logged-in Service Operator for an available active mini-kart with 84 percent battery
    When the Service Operator completes the repair with resolution "  Replaced steering assembly  "
    Then the maintenance ticket is Closed and a completion date is recorded
    And the maintenance ticket records the resolution "Replaced steering assembly"

  Scenario Outline: The mini-kart remains unavailable after closing its ticket when another critical fault is unresolved or the battery is insufficient
    Given a critical maintenance ticket is assigned to the logged-in Service Operator for an available active mini-kart with <battery> percent battery
    And the maintenance safety condition is "<condition>"
    When the Service Operator completes the repair with resolution "Replaced steering assembly"
    Then the maintenance ticket is Closed and a completion date is recorded
    And the mini-kart remains unavailable for new reservations with status "<status>"

    Examples:
      | condition                         | battery | status         |
      | another unresolved critical fault | 84      | In Maintenance |
      | insufficient battery              | 19      | Low Battery    |

  Scenario: Closing a maintenance ticket without a resolution shows the required message
    Given a critical maintenance ticket is assigned to the logged-in Service Operator for an available active mini-kart with 84 percent battery
    When the Service Operator submits the close form without a resolution
    Then the maintenance page displays "Resolution description is required."
    And the maintenance ticket remains "Assigned"

  Scenario: Closing the final maintenance ticket returns a safe active mini-kart to Available
    Given a critical maintenance ticket is assigned to the logged-in Service Operator for an available active mini-kart with 20 percent battery
    When the Service Operator completes the repair with resolution "Replaced steering assembly"
    Then the maintenance ticket is Closed and a completion date is recorded
    And there are no remaining open tickets for the mini-kart and its critical fault is cleared
    And the mini-kart is available for new reservations with status "Available"

  Scenario: Closing an already-closed maintenance ticket shows the already-closed message
    Given a critical maintenance ticket is assigned to the logged-in Service Operator for an available active mini-kart with 84 percent battery
    When the Service Operator completes the repair with resolution "Replaced steering assembly"
    Then the maintenance ticket is Closed and a completion date is recorded
    When the Service Operator attempts to close the same maintenance ticket again with resolution "Replaced steering assembly"
    Then the maintenance API rejects closure with message "Maintenance ticket is already closed."
