@KARTY-44
Feature: Configure the rules of use
  As a Municipal Worker
  I want to configure the maximum rental duration and hub capacities
  So that the municipal service operates within the agreed rules

  Background:
    Given I am signed in as a municipal worker

  Rule: The maximum reservation duration applies to new reservations

    @BR3 @BR12
    Scenario: Municipal Worker updates the maximum reservation duration
      When I set the maximum reservation duration to 45 minutes
      And I save the rule
      Then the municipal rules page shows "Rule updated."
      And the active maximum reservation duration is 45 minutes

    @BR3
    Scenario: Municipal Worker cannot set a non-positive maximum reservation duration
      When I set the maximum reservation duration to 0 minutes
      And I save the rule
      Then the municipal rules page shows "The value must be a positive number."

  Rule: Hub capacity cannot be lower than the current occupancy

    @BR6 @BR12
    Scenario: Municipal Worker sets a capacity equal to the current occupancy
      When I set the capacity of the "Central Square" hub to 5
      And I save that hub capacity
      Then the municipal rules page shows "Capacity updated."
      And the "Central Square" hub shows 5 of 5 spaces occupied

    @BR6
    Scenario: Municipal Worker cannot set a capacity below the current occupancy
      When I set the capacity of the "Central Square" hub to 4
      And I save that hub capacity
      Then the municipal rules page shows "Capacity cannot be lower than the number of karts currently parked."
