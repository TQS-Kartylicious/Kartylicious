import argparse
import itertools
import json
import os
import threading
import time
from datetime import datetime, timezone

import paho.mqtt.client as mqtt
from paho.mqtt import publish

PREFIX = "kartylicious/karts"
BROKER = os.environ.get("FLEET_MQTT_HOST", "mqtt")
CONTROL = "kartylicious/simulator/control"

DEFAULT_FLEET = {
    "K-101": (84, "central-square", True, False),
    "K-102": (20, "central-square", True, False),
    "K-103": (19, "central-square", True, False),
    "K-104": (71, None, False, False),
    "K-105": (63, "central-square", True, False),
    "K-106": (92, "central-square", True, False),
    "K-201": (18, "riverside-park", True, False),
    "K-202": (66, "riverside-park", True, False),
    "K-301": (56, "university-gardens", True, False),
    "K-302": (47, "university-gardens", True, False),
    "K-303": (73, "university-gardens", True, True),
}


def _env_rate(name, default):
    try:
        value = float(os.environ.get(name, default))
    except (TypeError, ValueError) as exc:
        raise ValueError(f"{name} must be a non-negative number") from exc
    if value < 0:
        raise ValueError(f"{name} must be a non-negative number")
    return value


def run():
    configured = os.environ.get("FLEET_SIMULATOR_FLEET")
    selection = (
        json.loads(configured)
        if configured
        else {kart: state[0] for kart, state in DEFAULT_FLEET.items()}
    )

    if not isinstance(selection, dict):
        raise ValueError("FLEET_SIMULATOR_FLEET must be a JSON object")

    now = time.monotonic()
    fleet = {}
    for kart_id, battery in selection.items():
        if type(battery) is not int or not 0 <= battery <= 100:
            raise ValueError(f"Invalid battery level for {kart_id}")
        _, hub_id, locked, critical_fault = DEFAULT_FLEET.get(
            kart_id, (0, None, True, False)
        )
        fleet[kart_id] = {
            "batteryLevel": float(battery),
            "hubId": hub_id,
            "locked": locked,
            "criticalFault": critical_fault,
            "_last_update": now,
        }

    publication_rate = _env_rate("FLEET_SIMULATOR_RATE", "10")
    drain_per_minute = _env_rate("FLEET_SIMULATOR_DRAIN_PER_MINUTE", "3")
    charge_per_minute = _env_rate("FLEET_SIMULATOR_CHARGE_PER_MINUTE", "5")

    if not fleet or publication_rate <= 0:
        raise ValueError("Configure at least one kart and a positive publication rate")

    guard = threading.Lock()
    client = mqtt.Client(
        mqtt.CallbackAPIVersion.VERSION2,
        client_id="kartylicious-fleet-simulator",
    )

    def connected(connection, _userdata, _flags, reason, _properties):
        if not reason.is_failure:
            connection.subscribe([(CONTROL, 1), (f"{PREFIX}/+/lock-command", 1)])

    def received(_connection, _userdata, message):
        try:
            with guard:
                if message.topic == CONTROL:
                    command = json.loads(message.payload)
                    kart_id = command.pop("kartId")
                    kart = fleet[kart_id]
                    allowed = {"batteryLevel", "hubId", "locked", "criticalFault"}
                    updates = {key: command[key] for key in allowed & command.keys()}

                    if "batteryLevel" in updates:
                        battery = updates["batteryLevel"]
                        if type(battery) is not int or not 0 <= battery <= 100:
                            raise ValueError("Invalid battery level")
                        updates["batteryLevel"] = float(battery)
                    if "hubId" in updates and updates["hubId"] is not None:
                        if not isinstance(updates["hubId"], str):
                            raise ValueError("Invalid hub ID")
                    if "locked" in updates and type(updates["locked"]) is not bool:
                        raise ValueError("Invalid lock state")
                    if (
                        "criticalFault" in updates
                        and type(updates["criticalFault"]) is not bool
                    ):
                        raise ValueError("Invalid critical-fault state")

                    kart.update(updates)
                    kart["_last_update"] = time.monotonic()
                else:
                    kart_id = message.topic.split("/")[-2]
                    if (
                        kart_id in fleet
                        and message.payload in (b"true", b"false")
                    ):
                        fleet[kart_id]["locked"] = message.payload == b"true"
                        fleet[kart_id]["_last_update"] = time.monotonic()
        except (KeyError, ValueError, TypeError, json.JSONDecodeError):
            print("Ignored invalid simulator control")

    client.on_connect = connected
    client.on_message = received
    client.connect_async(BROKER, 1883)
    client.loop_start()

    try:
        for kart_id in itertools.cycle(fleet):
            tick = time.monotonic()
            if client.is_connected():
                with guard:
                    kart = fleet[kart_id]
                    elapsed_minutes = max(0.0, tick - kart["_last_update"]) / 60.0

                    # A kart away from a hub and unlocked is considered in use.
                    # Karts at a hub recharge while parked there.
                    if kart["hubId"] is None and not kart["locked"]:
                        kart["batteryLevel"] -= drain_per_minute * elapsed_minutes
                    elif kart["hubId"] is not None:
                        kart["batteryLevel"] += charge_per_minute * elapsed_minutes

                    kart["batteryLevel"] = min(
                        100.0, max(0.0, kart["batteryLevel"])
                    )
                    kart["_last_update"] = tick
                    observation = {
                        "batteryLevel": int(round(kart["batteryLevel"])),
                        "hubId": kart["hubId"],
                        "locked": kart["locked"],
                        "criticalFault": kart["criticalFault"],
                        "recordedAt": datetime.now(timezone.utc).isoformat(
                            timespec="microseconds"
                        ),
                    }

                client.publish(
                    f"{PREFIX}/{kart_id}/telemetry",
                    json.dumps(observation),
                    qos=1,
                )

            time.sleep(max(0.0, 1.0 / publication_rate - (time.monotonic() - tick)))
    finally:
        client.loop_stop()
        client.disconnect()


def control():
    parser = argparse.ArgumentParser(
        description="Update synthetic observations for a configured kart"
    )
    parser.add_argument("command", choices=["set"])
    parser.add_argument("kart_id")
    parser.add_argument("--hub", help="Seeded hub ID or 'outside'")
    parser.add_argument("--battery", type=int, choices=range(101), metavar="0..100")
    parser.add_argument("--locked", choices=["true", "false"])
    parser.add_argument("--critical-fault", choices=["true", "false"])
    args = parser.parse_args()

    event = {"kartId": args.kart_id}
    if args.hub is not None:
        event["hubId"] = None if args.hub == "outside" else args.hub
    if args.battery is not None:
        event["batteryLevel"] = args.battery
    if args.locked is not None:
        event["locked"] = args.locked == "true"
    if args.critical_fault is not None:
        event["criticalFault"] = args.critical_fault == "true"
    if len(event) == 1:
        parser.error("Specify at least one observation field")

    publish.single(
        CONTROL,
        json.dumps(event),
        qos=1,
        hostname=BROKER,
    )


if __name__ == "__main__":
    import sys

    if len(sys.argv) > 1:
        control()
    else:
        run()

