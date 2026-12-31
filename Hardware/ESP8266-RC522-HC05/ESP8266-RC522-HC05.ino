/*
 * GaadiAdda College Edition — ESP8266 (NodeMCU) + RC522 + HC-05 UID Bridge
 *
 * Compatible with Android/Gatekeeper-App Classic Bluetooth SPP transport
 * (Hc05SppClient / Hc05Frames at 9600 baud, newline-terminated uppercase hex).
 *
 * Wiring (NodeMCU ESP8266):
 *   RC522 SDA/SS  -> D8 (GPIO15)
 *   RC522 SCK     -> D5 (GPIO14)
 *   RC522 MOSI    -> D7 (GPIO13)
 *   RC522 MISO    -> D6 (GPIO12)
 *   RC522 RST     -> D2 (GPIO4)
 *   RC522 3.3V    -> 3V3   (DO NOT connect RC522 to 5V)
 *   RC522 GND     -> GND
 *
 *   HC-05 TXD     -> D3 (GPIO0)  [NodeMCU RX]
 *   HC-05 RXD     -> D4 (GPIO2)  [NodeMCU TX -> voltage divider to 3.3V if needed]
 *   HC-05 VCC     -> VU / 5V
 *   HC-05 GND     -> GND
 *
 * Notes:
 * - GPIO15 (D8), GPIO0 (D3), and GPIO2 (D4) are ESP8266 boot-strapping pins.
 *   If flashing fails, temporarily disconnect HC-05 TXD/RXD from D3/D4 while uploading.
 * - Preserves leading zero bytes (e.g., 0x04 -> "04").
 * - No gate actuator / relay control is included.
 * - Keep DEBUG_SERIAL set to 0 outside bench wiring tests (avoids logging card UIDs).
 */

#include <SPI.h>
#include <MFRC522.h>
#include <SoftwareSerial.h>

#define SS_PIN    D8  // GPIO15
#define RST_PIN   D2  // GPIO4

#define BT_RX_PIN D3  // GPIO0 <- HC-05 TXD
#define BT_TX_PIN D4  // GPIO2 -> HC-05 RXD (via voltage divider)

#define BT_BAUD       9600
#define SERIAL_BAUD   115200
#define DEDUPE_MS     1500
#define DEBUG_SERIAL  0  // Set to 1 ONLY for temporary local wiring bench tests

MFRC522 rfid(SS_PIN, RST_PIN);
SoftwareSerial btSerial(BT_RX_PIN, BT_TX_PIN);

String lastUid = "";
unsigned long lastSentMs = 0;

String readUidHex() {
  String uid = "";
  uid.reserve(rfid.uid.size * 2);
  for (byte i = 0; i < rfid.uid.size; i++) {
    if (rfid.uid.uidByte[i] < 0x10) {
      uid += '0';  // Preserve leading zero bytes
    }
    uid += String(rfid.uid.uidByte[i], HEX);
  }
  uid.toUpperCase();
  return uid;
}

void setup() {
  Serial.begin(SERIAL_BAUD);
  btSerial.begin(BT_BAUD);

  SPI.begin();
  rfid.PCD_Init();
  delay(50);
  rfid.PCD_SetAntennaGain(rfid.RxGain_max);

  Serial.println();
  Serial.println("Ready: RC522 + HC-05 UID-only bridge");

  // Version check helps confirm SPI wiring (0x91/0x92 = OK; 0x00/0xFF = check wiring/3.3V)
  byte version = rfid.PCD_ReadRegister(rfid.VersionReg);
  Serial.print("RC522 Firmware Version: 0x");
  if (version < 0x10) Serial.print('0');
  Serial.println(version, HEX);
  if (version == 0x00 || version == 0xFF) {
    Serial.println("WARNING: RC522 not detected. Check 3.3V power and SPI wiring.");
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

  if (uid.length() >= 2 && uid.length() <= 20 && (uid != lastUid || (now - lastSentMs) > DEDUPE_MS)) {
    lastUid = uid;
    lastSentMs = now;

    // Sends uppercase hex UID followed by CRLF (\r\n) over HC-05 SPP.
    btSerial.println(uid);

#if DEBUG_SERIAL
    Serial.print("[BENCH ONLY] Card UID sent over HC-05: ");
    Serial.println(uid);
#else
    Serial.println("Card read transmitted over HC-05.");
#endif
  }

  rfid.PICC_HaltA();
  rfid.PCD_StopCrypto1();
  delay(20);
}
