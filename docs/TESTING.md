# Test plan
Record each test PASS/FAIL/BLOCKED with timestamp, commit, environment, evidence and owner. Untested is not PASS.
| Case | Expected |
|---|---|
| T01 valid registration, multiple vehicles | Pending verification; unique plates |
| T02 duplicate student/plate; simultaneous creation | one accepted, duplicate rejected |
| T03 wrong/duplicate card or unauthenticated link | deny, no mutation |
| T04 verified link and resolve | correct student and eligible plates; no raw UID in logs |
| T05 valid entry, duplicate entry | one open visit; second denied |
| T06 valid exit, no visit, duplicate exit | one close; invalid denied |
| T07 owner lock, then owner and recipient exit | both denied; no close |
| T08 unlock and valid exit | authorized if all other guards pass |
| T09 concurrent lock and exit | serial order; no authorization after committed lock |
| T10 permanent/temporary share | recipient own card; start/end enforced; no reshare/unlock |
| T11 expired/revoked share and suspended student/card | deny; audited |
| T12 cross-student/campus/gate access | forbidden; no PII leakage |
| T13 lost response retry same event key | same result, no duplicate |
| T14 reused event key different payload | conflict |
| T15 offline fresh eligible entry | provisional, queue persisted, reconnect reconciles |
| T16 stale cache/known locked offline exit | denied |
| T17 unavailable independent admin | denied; manual exception not enabled |
| T18 invalid/expired/reused approval | denied; no visit close |
| T19 conflicting offline entry/exit | conflict dashboard; no silent overwrite |
| T20 app kill/reboot/device revoke | queue safe, cache/authorization fail safe |
| T21 BLE malformed/duplicate/disconnect | reject or retry, no unintended gate action |
| T22 UI responsive, keyboard/screen reader | labels, focus, readable contrast, explicit status |
| T23 privacy/security | auth, redacted logs, injection, rate limit, secure storage |
| T24 backup restore and migration upgrade | restore tested staging data and constraints |
| T25 real hardware | approved actual card reads correctly; no raw UID persistence |
## Pilot acceptance
All R01–R14 mapped to tests above; no critical security, duplicate visits or unauthorized exits. Actual hardware/mobile and college operational sign-off mandatory. Test denial/escalation in supervised drill without preventing emergency movement. Measure p95 decision latency and cache/recovery performance under agreed load.
