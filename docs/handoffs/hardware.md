# hardware handoff

- Status: BLOCKED on real reader/card specifications (BLE frame v1 transport & mock driver scaffolded)
- Owner: coding agent
- Scope: Hardware/ESP32-RFID; HARDWARE, DECISIONS, SECURITY.
- Date / branch / milestone: 2026-12-19 / `feat/m0-m1-bootstrap` / M4
- Files changed:
  - `Hardware/ESP32-RFID/include/ble_frame_v1.h`
  - `Hardware/ESP32-RFID/include/reader_driver.h`
  - `Hardware/ESP32-RFID/src/ble_frame_v1.c`
  - `Hardware/ESP32-RFID/src/mock_reader_driver.c`
  - `Hardware/ESP32-RFID/tests/test_ble_frame_v1.py`
- Tested commands/results:
  - `python Hardware\ESP32-RFID\tests\test_ble_frame_v1.py` → PASS (4/4 tests, 0.000s, SIMULATED ONLY)
  - ESP32 firmware compile: NOT RUN (`pio`/`arduino-cli` not installed).
  - Physical RFID card read: BLOCKED (reader model, frequency/protocol, pins, and logic levels unspecified).
- Blockers: Confirm RFID reader model, card technology, ESP32 board, power/wiring, and BLE pairing security options.
- Next action: Implement real `reader_driver` after hardware specs are confirmed, pin toolchain, and run physical read-only test with approved college card.
