package pt.ua.kartylicious.payments.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "stripe_webhook_events")
public class WebhookEventEntity {
  @Id
  @Column(name = "event_id", nullable = false, length = 255)
  private String eventId;

  @Column(nullable = false, length = 128)
  private String type;

  @Column(name = "provider_object_id", length = 255)
  private String providerObjectId;

  @Column(nullable = false, length = 32)
  private String outcome;

  @Column(name = "received_at", nullable = false)
  private Instant receivedAt;

  @Column(name = "processed_at")
  private Instant processedAt;

  protected WebhookEventEntity() {}

  public WebhookEventEntity(
      String eventId,
      String type,
      String providerObjectId,
      String outcome,
      Instant receivedAt,
      Instant processedAt) {
    this.eventId = eventId;
    this.type = type;
    this.providerObjectId = providerObjectId;
    this.outcome = outcome;
    this.receivedAt = receivedAt;
    this.processedAt = processedAt;
  }

  public String getEventId() {
    return eventId;
  }

  public String getType() {
    return type;
  }

  public String getOutcome() {
    return outcome;
  }

  public Instant getReceivedAt() {
    return receivedAt;
  }

  public Instant getProcessedAt() {
    return processedAt;
  }

  public void complete(String outcome, Instant processedAt) {
    this.outcome = outcome;
    this.processedAt = processedAt;
  }
}
