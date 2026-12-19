# hardware handoff

- Status: ON STANDBY (per user request; BLE frame v1 transport & mock driver complete)
- Owner: coding agent
- Scope: Hardware/ESP32-RFID; HARDWARE, DECISIONS, SECURITY.
- Date / branch / milestone: 2026-12-19 / `feat/m0-m1-bootstrap` / M4
- Files changed:
  - `Hardware/ESP32-RFID/include/{ble_frame_v1.h,reader_driver.h}`
  - `Hardware/ESP32-RFID/src/{ble_frame_v1.c,mock_reader_driver.c}`
  - `Hardware/ESP32-RFID/tests/test_ble_frame_v1.py`
- Tested commands/results:
  - `python Hardware\ESP32-RFID\tests\test_ble_frame_v1.py` → PASS (4/4 tests, 0.000s, SIMULATED ONLY)
  - ESP32 firmware compile & real card test (T25): ON STANDBY (toolchain missing; reader model/protocol unspecified).
- Next action: Resume when physical RFID reader model, frequency/protocol, pins, and approved test card are provided.
