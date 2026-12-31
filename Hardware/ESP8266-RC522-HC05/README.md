# ESP8266 (NodeMCU) + RC522 + HC-05 RFID Bridge

Prototype Arduino sketch for the GaadiAdda College Edition **HC-05 Classic Bluetooth SPP** reader mode used by `Android/Gatekeeper-App`.

> Note: The target BLE architecture remains under [`../ESP32-RFID/`](../ESP32-RFID/). This folder stores the ESP8266 + HC-05 bridge sketch without altering `ESP32-RFID`.

## Files

- [`ESP8266-RC522-HC05.ino`](ESP8266-RC522-HC05.ino) — Open directly in Arduino IDE (folder name matches `.ino` filename).

## Wiring (NodeMCU ESP8266)

| Module Pin | NodeMCU Pin | GPIO | Notes |
| --- | --- | --- | --- |
| RC522 `SDA/SS` | `D8` | GPIO15 | SPI chip select |
| RC522 `SCK` | `D5` | GPIO14 | SPI clock |
| RC522 `MOSI` | `D7` | GPIO13 | SPI MOSI |
| RC522 `MISO` | `D6` | GPIO12 | SPI MISO |
| RC522 `RST` | `D2` | GPIO4 | Reset |
| RC522 `3.3V` | `3V3` | — | **Never connect RC522 to 5V** |
| RC522 `GND` | `GND` | — | Common ground |
| HC-05 `TXD` | `D3` | GPIO0 | `SoftwareSerial` RX |
| HC-05 `RXD` | `D4` | GPIO2 | `SoftwareSerial` TX (use voltage divider) |
| HC-05 `VCC` | `VU` / `5V` | — | Power |
| HC-05 `GND` | `GND` | — | Common ground |

## Arduino IDE Setup

1. Install **ESP8266 Boards** (`esp8266` by ESP8266 Community).
2. Install library **MFRC522** (by GithubCommunity / Miguel Balboa).
3. Select board: **NodeMCU 1.0 (ESP-12E Module)**.
4. If uploading fails, temporarily disconnect HC-05 `TXD`/`RXD` from `D3`/`D4` while flashing (GPIO0/GPIO2 are boot-strapping pins).
5. Open Serial Monitor at **115200 baud**:
   - `RC522 Firmware Version: 0x91` or `0x92` confirms SPI wiring is working.
   - `0x00` or `0xFF` means check RC522 3.3V power and SPI jumper wires.

## Protocol & Security Notes

- Sends newline-terminated uppercase hex UID (`\r\n`) at **9600 baud** over HC-05 SPP, preserving leading `0x00` bytes.
- Matches `Android/Gatekeeper-App`'s `Hc05SppClient` and `Hc05Frames` parser.
- `DEDUPE_MS = 1500` prevents rapid duplicate transmissions while a card is held near the antenna.
- `DEBUG_SERIAL` defaults to `0` so raw card UIDs are not printed to Serial Monitor outside bench tests.
- No automatic gate/barrier actuation is included.
