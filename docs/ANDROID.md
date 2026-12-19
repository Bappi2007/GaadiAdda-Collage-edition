# Gatekeeper Android implementation
Stack: Kotlin, Jetpack Compose, Material, ViewModel/StateFlow, repository pattern, Retrofit/OkHttp, Room, WorkManager, native Bluetooth APIs; choose compatible dependency versions at build time. Do not hardcode supported OS before testing the college's device inventory.
## Layers
- ui: login, mode dashboard, reader pairing, card linking, scan result/plate picker, decision, history/sync, settings.
- domain: resolve card, link, decide entry/exit, offline entry, request exception, sync use cases.
- data: DTO/API client, Room DAOs/cache, auth storage, repository adapters.
- ble: discovery filtered service UUID, permission handling, connect/bond, subscribe, frame parsing, ACK/dedup, disconnect/reconnect.
- workers: bounded retry for queue sync; no indefinite background scanning requirement. Foreground UI shows current connection state.
## BLE permissions
Request runtime permissions appropriate to OS; explain denial; do not request location unless the platform/version actually requires it. Discover only approved readers. Handle Bluetooth off, permission denied, disconnect, malformed frame, duplicate/replay and scan timeout. On link, online gatekeeper checks identity before send. Do not treat receipt of BLE packet as entry.
## Local data
Keep raw UID in memory only until resolve or keyed offline match; clear on timeout/navigation. Persist opaque references, event UUID, safe metadata in encrypted queue. Never store password. Revalidate session/device/gate and use TLS. On device revoked, stop gate decisions and enter controlled recovery.
## State model
Idle → AwaitingScan → Resolving → PlateChoice → ConfirmPhysical → Submitting → Authorized/Denied/Provisional/Error. Separate Link flow. On unknown response retry same event ID. New physical action creates new ID, not retry. Keep result until acknowledged; no double submit.
## Build/test
Create Gradle wrapper, application id proposed com.gaadiadda.college.gatekeeper, debug env for local emulator API, release config via secure variables. Unit-test parsing/policy/queue; instrument permissions and UI; test on actual phone + ESP32 before declaring integration done.
