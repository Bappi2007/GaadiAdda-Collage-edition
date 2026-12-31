# ESP8266 (NodeMCU) + RC522 + HC-05 RFID Bridge

Arduino sketch for the GaadiAdda College Edition **HC-05 Classic Bluetooth SPP** reader mode used by `Android/Gatekeeper-App`.

> Note: The target BLE architecture remains under [`../ESP32-RFID/`](../ESP32-RFID/). This folder stores the ESP8266 + HC-05 bridge sketch without altering `ESP32-RFID`.

## Files

- [`ESP8266-RC522-HC05.ino`](ESP8266-RC522-HC05.ino) — Open directly in Arduino IDE (folder name matches `.ino` filename).

## Verified Wiring (NodeMCU ESP8266)

Uses `D1`/`D2` for HC-05 (verified working at `9600` baud) to avoid `D3`/`D4` boot-strapping pin conflicts. RC522 `RST` is moved to `D0`.

| Module Pin | NodeMCU Pin | GPIO | Notes |
| --- | --- | --- | --- |
| RC522 `SDA/SS` | `D8` | GPIO15 | SPI chip select |
| RC522 `SCK` | `D5` | GPIO14 | SPI clock |
| RC522 `MOSI` | `D7` | GPIO13 | SPI MOSI |
| RC522 `MISO` | `D6` | GPIO12 | SPI MISO |
| RC522 `RST` | `D0` | GPIO16 | Reset (moved from `D2`) |
| RC522 `3.3V` | `3V3` | — | **Never connect RC522 to 5V** |
| RC522 `GND` | `GND` | — | Common ground |
| HC-05 `TXD` | `D1` | GPIO5 | `SoftwareSerial` RX |
| HC-05 `RXD` | `D2` | GPIO4 | `SoftwareSerial` TX (direct 3.3V wire — no voltage divider on NodeMCU) |
| HC-05 `VCC` | `VU` / `VIN` | — | 5V power |
| HC-05 `GND` | `GND` | — | Common ground |

## Arduino IDE Setup

1. Install **ESP8266 Boards** (`esp8266` by ESP8266 Community).
2. Install library **MFRC522** (by GithubCommunity / Miguel Balboa).
3. Select board: **NodeMCU 1.0 (ESP-12E Module)**.
4. Open Serial Monitor at **115200 baud**:
   - `RC522 VersionReg: 0x91` or `0x92` confirms SPI wiring is working.
   - `0x00` or `0xFF` means check RC522 `3V3` power, `GND`, and SPI jumper wires (`RST=D0`).

## Protocol & Security Notes

- Sends newline-terminated uppercase hex UID (`\r\n`, 2–20 even hex chars) at **9600 baud** over HC-05 SPP, preserving leading `0x00` bytes.
- Never sends banner or debug strings over `btSerial` (prevents `Unreadable data received` in `Hc05SppClient`).
- Matches `Android/Gatekeeper-App`'s `Hc05SppClient` (`DEDUPE_MS = 1500`) and `Hc05Frames` parser.
- `SERIAL_PRINT_UID` defaults to `0` so raw card UIDs are not printed to Serial Monitor outside bench tests (set to `1` temporarily in Arduino IDE when checking reads locally).
- No automatic gate/barrier actuation is included.
