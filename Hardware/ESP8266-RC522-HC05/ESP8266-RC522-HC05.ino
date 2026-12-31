/*
 * GaadiAdda College Edition — ESP8266 (NodeMCU) + RC522 + HC-05 RFID Bridge
 *
 * Verified working Bluetooth SPP configuration:
 *   - Android match : Hc05SppClient.kt + Hc05Frames.kt
 *   - SPP UUID      : 00001101-0000-1000-8000-00805F9B34FB (HC-05 default)
 *   - Baud rate     : 9600 (verified via PING_BAUD_9600), 115200 (USB Serial)
 *   - Frame format  : Pure uppercase hex UID (2..10 bytes, leading zeros kept) + CRLF (\r\n)
 *                     Example sent over HC-05: 04A1B2C3\r\n
 *   - Dedupe        : 1500 ms (matches Hc05SppClient.DEDUPE_MS)
 *   - Clean stream  : NEVER send debug/banner text on btSerial (only raw hex UID lines).
 *
 * Verified Wiring (NodeMCU ESP8266 — avoids D3/D4 boot-strapping pins):
 *   RC522 SDA/SS  -> D8 (GPIO15)
 *   RC522 SCK     -> D5 (GPIO14)
 *   RC522 MOSI    -> D7 (GPIO13)
 *   RC522 MISO    -> D6 (GPIO12)
 *   RC522 RST     -> D0 (GPIO16)
 *   RC522 3.3V    -> 3V3   (NEVER connect RC522 to 5V)
 *   RC522 GND     -> GND
 *
 *   HC-05 TXD     -> D1 (GPIO5)  [NodeMCU SoftwareSerial RX]
 *   HC-05 RXD     -> D2 (GPIO4)  [NodeMCU SoftwareSerial TX — direct 3.3V wire, no divider]
 *   HC-05 VCC     -> VU / VIN (5V)
 *   HC-05 GND     -> GND (common ground with NodeMCU)
 *
 * Notes:
 *   - RC522 ONLY reads 13.56 MHz (ISO14443A / MIFARE) cards, NOT 125 kHz EM4100 cards.
 *   - Keep SERIAL_PRINT_UID 0 outside bench tests (prevents raw UID logs in production).
 */

#include <SPI.h>
#include <MFRC522.h>
#include <SoftwareSerial.h>

#define SS_PIN    D8  // GPIO15 -> RC522 SDA/SS
#define RST_PIN   D0  // GPIO16 -> RC522 RST
#define BT_RX_PIN D1  // GPIO5  <- HC-05 TXD
#define BT_TX_PIN D2  // GPIO4  -> HC-05 RXD (direct 3.3V wire, no voltage divider)

#define BT_BAUD          9600
#define SERIAL_BAUD      115200
#define DEDUPE_MS        1500
#define SERIAL_PRINT_UID 0  // Set to 1 ONLY for local bench testing in USB Serial Monitor

MFRC522 rfid(SS_PIN, RST_PIN);
SoftwareSerial btSerial(BT_RX_PIN, BT_TX_PIN);

String lastUid = "";
unsigned long lastSentMs = 0;

String readUidHex() {
  String uid = "";
  uid.reserve(rfid.uid.size * 2);
  for (byte i = 0; i < rfid.uid.size; i++) {
    if (rfid.uid.uidByte[i] < 0x10) {
      uid += '0';  // Keep leading zero byte (matches Android/backend hashing)
    }
    uid += String(rfid.uid.uidByte[i], HEX);
  }
  uid.toUpperCase();
  return uid;
}

void resetAndInitRc522() {
  // Explicit hardware reset pulse helps clone RC522 boards initialize reliably.
  pinMode(RST_PIN, OUTPUT);
  digitalWrite(RST_PIN, LOW);
  delay(50);
  digitalWrite(RST_PIN, HIGH);
  delay(50);

  SPI.begin();
  rfid.PCD_Init();
  delay(50);
  rfid.PCD_SetAntennaGain(rfid.RxGain_max);
}

void setup() {
  Serial.begin(SERIAL_BAUD);
  btSerial.begin(BT_BAUD);
  delay(150);

  resetAndInitRc522();

  Serial.println();
  Serial.println("Ready: GaadiAdda RC522 + HC-05 bridge (D1=RX, D2=TX, 9600 SPP)");

  byte version = rfid.PCD_ReadRegister(rfid.VersionReg);
  Serial.print("RC522 VersionReg: 0x");
  if (version < 0x10) Serial.print('0');
  Serial.println(version, HEX);

  if (version == 0x00 || version == 0xFF) {
    Serial.println("ERROR: RC522 not detected! Check 3.3V power, GND, and SPI wires (RST=D0).");
  } else {
    Serial.println("OK: RC522 ready. Tap a 13.56 MHz RFID card.");
  }
}

void loop() {
  yield();

  if (!rfid.PICC_IsNewCardPresent() || !rfid.PICC_ReadCardSerial()) {
    delay(20);
    return;
  }

  String uid = readUidHex();
  unsigned long now = millis();

  // Android Hc05Frames accepts 1..10 bytes (2..20 hex chars, even length).
  bool validLen = (uid.length() >= 2 && uid.length() <= 20 && (uid.length() % 2 == 0));
  bool notDuplicate = (uid != lastUid || (now - lastSentMs) > DEDUPE_MS);

  if (validLen && notDuplicate) {
    lastUid = uid;
    lastSentMs = now;

    // 1. Send ONLY clean uppercase hex UID + CRLF to Android app via HC-05.
    btSerial.println(uid);

    // 2. USB Serial Monitor output (never touches btSerial).
#if SERIAL_PRINT_UID
    Serial.print("UID sent over HC-05: ");
    Serial.println(uid);
#else
    Serial.println("Card scanned and sent over HC-05.");
#endif
  }

  rfid.PICC_HaltA();
  rfid.PCD_StopCrypto1();
  delay(20);
}
