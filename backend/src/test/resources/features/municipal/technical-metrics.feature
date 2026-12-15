@KARTY-47
Feature: View technical metrics
  As a Municipal Worker
  I want to view the platform's technical health metrics
  So that I can confirm the service is reliable and vehicle data is up to date

  Rule: Municipal Workers can view API health and telemetry state

    @KARTY-47-empty-metrics @BR12 @BR14
    Scenario: Municipal Worker views metrics and the exact no-recent-telemetry message
      Given I am signed in as a municipal worker
      And I record a successful hub-list request for latency
      Then the technical metrics show "Booking API latency (p95)" as "N/A"
      And the technical metrics show "Hub list API latency (p95)" as "N/A"
      When I generate a hub-list latency observation as an End User
      And the technical metrics show "Hub list API latency (p95)" as a measured value in milliseconds
      And the technical metrics show "Hub detail API latency (p95)" as "N/A"
      And the technical metrics show "API error rate" as "0%"
      And the technical metrics show "Telemetry processing lag" as "N/A"
      And the technical metrics dashboard shows "No recent telemetry received."

    @BR14
    Scenario: A mounted dashboard updates when telemetry becomes delayed
      Given I am observing requests to the technical metrics endpoint
      And I am signed in as a municipal worker
      When telemetry becomes delayed while the dashboard is open
      Then the mounted technical metrics dashboard updates to show delayed status without reload

    @BR12 @BR14
    Scenario: Polling does not overlap and keeps the last snapshot on refresh failure
      Given the technical metrics endpoint delays its response for 12000 milliseconds
      And I am signed in as a municipal worker
      Then the slow technical metrics poll does not overlap
      When the next technical metrics refresh fails
      Then the last successful technical metrics snapshot remains visible
      When the technical metrics refresh succeeds again
      Then the background error is cleared and the new snapshot is visible
      When I log out of the technical metrics dashboard
      Then technical metrics polling stops after unmount

    @BR12
    Scenario: Unmounting cancels an active refresh and prevents later polling
      Given the technical metrics endpoint delays its response for 10000 milliseconds
      And I am signed in as a municipal worker
      When I log out while the technical metrics request is active
      Then the active technical metrics request is cancelled and polling stops

    @BR12
    Scenario: Polling follows a replacement authentication token without duplication
      Given the technical metrics endpoint delays its response for 12000 milliseconds
      And I am signed in as a municipal worker
      When I sign in as a different municipal worker
      Then technical metrics polling uses the replacement token without overlap
