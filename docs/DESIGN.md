# UI/UX and branding
Use Shared/Branding/logo.webp and palette.json byte-for-byte (original uploaded materials). Do not redraw or recolor. Place original logo on white or light grey, preserve aspect ratio and clear space. It includes original mobility service icons; do not imply those services are enabled. Display "College Edition" as a separate text subtitle. Avoid cropping/stretching. For app launcher icon, request an approved simplified derivative; for now use the original inside a padded adaptive icon and inspect legibility.
## Canonical colors
| Token | Hex | Usage |
|---|---|---|
| Navy | #082B68 | headings, primary controls, navigation/text |
| Orange | #FF6900 | highlights, active indicators, CTA accent |
| White | #FFFFFF | surfaces, main background |
| Light grey | #F3F6FA | dashboard background, alternate panels |
Original suggested balance: white 45%, navy 30%, grey 18%, orange 7%. Use navy text on orange or navy button/white text for normal-size actionable text because white-on-orange supplied accent has insufficient contrast for normal text. Preserve source JSON; document accessibility override. Use clearly visible navy/grey focus and borders when light grey is too subtle.
## Status
Add semantic success #166534, warning #92400E, error #B91C1C and neutral #475569 as proposed accessibility tokens, distinct from brand. Pair each with icon and plain label (AUTHORIZED, DENIED, PROVISIONAL ENTRY, MANUAL EXCEPTION, PENDING SYNC). Never rely on color alone. Do not use orange for approved exit state.
## Student portal
Responsive navigation: Overview, Vehicles, Sharing, History, Profile. Registration stepper (identity/academic/account/vehicles), duplicate field feedback; verification pending card with gate instructions. Vehicle cards show plate, access role, exit lock, current visit hint and last updated. Lock/unlock confirmation explains all drivers blocked on exit. Share form: exact student ID, recipient confirmation, permanent/temporary selection, start/end date/time, revoke confirmation. Shared vehicles show expiry and no owner controls. History filters and empty/error states.
## Admin dashboard
Desktop sidebar with Overview, Students, Vehicles, Visits, Gates & Devices, Staff, Offline/Exceptions, Audit. KPI cards only meaningful counts with time/filter scope. Active visits and sync conflicts prioritized. Tables searchable/paginated, status text, details drawer, audit actor/reason/time. Admin cannot edit lock. Destructive actions demand reason + confirmation. Do not export raw RFID values.
## Android gatekeeper
Portrait-first, large readable text and touch targets, outdoor contrast. Login → gate/device status → ENTRY / EXIT / LINK mode. Connection bar (BLE, API, cache freshness, queue count). Scan card → student minimal details → plate selection → physical confirmation → server decision. Show big decision word, reason, plate, timestamp, and next scan action. Prevent duplicate confirmation while request pending; support same-event retry. Offline banner always visible, no fake green online success. Separate sync screen with pending/conflict; manual exception flow disabled until approved.
## Layout
System fonts/Inter fallback on web, Material typography in Android; 8px spacing rhythm, 12px surfaces, consistent 44px+ touch targets, keyboard focus, form labels not placeholder-only, meaningful screen-reader labels, mobile layout 360px up. No decorative charts or filler. Use original logo in login and headers; use plain text on small dense views.
