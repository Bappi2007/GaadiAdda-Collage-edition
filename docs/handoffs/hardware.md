# hardware handoff

- Status: CONFIRMED ACTUAL HARDWARE (**ESP8266 + RC522 + HC-05 Classic Bluetooth SPP**)
- Owner: coding agent
- Scope: Hardware/ESP32-RFID, Android HC-05 SPP client.
- Date / branch: 2026-12-19 / `main`
- Confirmed reader behavior (from user hardware spec):
  - **MCU / Reader / Radio:** ESP8266 NodeMCU/D1 Mini + RC522 (13.56 MHz, read-only UID) + HC-05 (Classic Bluetooth SPP, UUID `00001101-0000-1000-8000-00805F9B34FB`, `9600` baud).
  - **Wire format:** plain ASCII uppercase hex UID terminated by `\r\n` (e.g., `DEC165C0\r\n`), `1500ms` dedupe cooldown.
  - **Security override vs raw example:** Instead of unauthenticated `GET /cards/{uid}` (which would put raw UID in URLs/logs), Android sends `{ uidHex, gateId, deviceId }` inside the HTTPS POST body of `POST /api/v1/gate/cards/resolve` (authenticated gatekeeper role; server stores/looks up keyed HMAC digest only).
- Note: Earlier `docs/HARDWARE.md` assumed ESP32 + BLE GATT. `ble_frame_v1.*` files remain kept for optional future ESP32/iOS migration.
- Next action: Pair `HC-05` in Android Settings (PIN `1234` or `0000`), install the latest GitHub Actions APK, sign in as `gatekeeper.synth`, tap a registered card, and confirm live auto-lookup.
