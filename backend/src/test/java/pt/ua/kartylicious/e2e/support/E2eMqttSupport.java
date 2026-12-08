package pt.ua.kartylicious.e2e.support;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

/** Publishes deterministic synthetic telemetry to the E2E broker. */
public final class E2eMqttSupport {

  private E2eMqttSupport() {}

  public static void publishObservation(
      String kartId,
      String reportedHubId,
      int batteryLevel,
      boolean locked,
      boolean criticalFault,
      Instant recordedAt)
      throws Exception {
    var payload =
        """
        {"batteryLevel":%d,"hubId":%s,"locked":%s,"criticalFault":%s,"recordedAt":"%s"}
        """
            .formatted(
                batteryLevel,
                reportedHubId == null ? "null" : "\"" + reportedHubId + "\"",
                locked,
                criticalFault,
                recordedAt);
    var client =
        new MqttClient(
            E2eSupport.mqttUrl(),
            "kartylicious-e2e-" + UUID.randomUUID(),
            new MemoryPersistence());
    try {
      client.connect();
      client.publish(
          "kartylicious/karts/" + kartId + "/telemetry",
          payload.getBytes(StandardCharsets.UTF_8),
          1,
          true);
    } finally {
      if (client.isConnected()) {
        client.disconnect();
      }
      client.close();
    }
  }
}
