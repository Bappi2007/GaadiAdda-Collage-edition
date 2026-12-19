# ESP32 RFID reader and BLE contract
## Hardware
- ESP32 development board, compatible RFID reader, appropriate power supply and wiring/enclosure.
- User has built RFID reader prototype. Actual reader and card frequency/protocol not specified. Verify supported technology and read-only UID retrieval with an approved college test card. Do not assume RC522 or NFC compatibility. Do not write or alter college cards. Identify model/pins/supply/logic levels from board documentation before wiring.
- No relay or automatic gate mechanism in MVP. LED/buzzer optionally signals scan transferred, not access granted.
## Firmware architecture
reader_driver (read UID bytes), scan_debounce, ble_service, device_config, diagnostic status (redacted). Use ESP-IDF or Arduino ESP32 after board confirmation; choose one and pin toolchain. Never store student profiles or raw UID logs. Clear transient data after final ACK/timeout.
## Proposed custom GATT contract (both teams use same IDs)
Service: 8b4d1000-79a1-46bc-9c8c-9d90a9c78001
SCAN characteristic (indicate/read disabled unless justified): 8b4d1001-79a1-46bc-9c8c-9d90a9c78001
ACK characteristic (write with response): 8b4d1002-79a1-46bc-9c8c-9d90a9c78001
STATUS characteristic (read/notify): 8b4d1003-79a1-46bc-9c8c-9d90a9c78001
Frame v1 binary: version u8=1 | type u8=1 (scan) | seq uint32 LE | uidLen u8 | uidBytes[uidLen]. For prototype UID length 1..10 (verify actual reader first); maximum frame 17 bytes within typical minimum BLE payload. ACK frame version u8=1 | type u8=2 | seq uint32 LE | result u8 (0 accepted transport, 1 retry, 2 reject). STATUS version u8 | status u8 (0 ready,1 busy,2 reader error). Sequence is per connection/session, not backend event ID. Android dedup by reader/session/sequence and creates backend event UUID only on physical confirmation. ACK means transport only. Require appropriate encrypted/authenticated pairing and approved device binding before accepting scans; UID alone cannot authenticate reader.
## Reliability
Debounce same card while held; remove/re-present before repeated event, configurable timing after tests. One in-flight scan, bounded retransmission same seq if no application ACK; handle disconnect without indefinitely storing UID. Android validates exact length/version/type, rejects malformed packet. On reconnect establish a new session and require fresh scan. Reader advertise non-sensitive identifier; authorized pairing/provisioning process.
## Tests
Mock driver scans (including leading zero), malformed frame, duplicate seq, disconnect mid-scan, reconnect, sustained scan, scanner power loss and physical card compatibility. Verify actual board build and phone integration; log only event status, not UID.
