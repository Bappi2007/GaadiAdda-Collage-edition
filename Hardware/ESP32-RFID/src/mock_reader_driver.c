#include "reader_driver.h"
#include <string.h>

/*
 * SIMULATOR ONLY — mock reader driver for host-side transport tests.
 * Emits a synthetic UID including a leading 0x00 byte to verify byte preservation.
 */
static int mock_emitted = 0;

static int mock_init(void) {
  mock_emitted = 0;
  return 0;
}

static int mock_poll_uid(uint8_t *out_uid, uint8_t max_len) {
  static const uint8_t synthetic_uid[4] = {0x00, 0xA1, 0xB2, 0xC3};
  if (mock_emitted || !out_uid || max_len < sizeof(synthetic_uid)) {
    return 0;
  }
  memcpy(out_uid, synthetic_uid, sizeof(synthetic_uid));
  mock_emitted = 1;
  return (int)sizeof(synthetic_uid);
}

static void mock_clear_transient(void) {
  /* No raw UID persistence in firmware. */
}

static const ga_reader_driver_t MOCK_DRIVER = {
    .init = mock_init,
    .poll_uid = mock_poll_uid,
    .clear_transient = mock_clear_transient,
};

const ga_reader_driver_t *ga_mock_reader_driver(void) {
  return &MOCK_DRIVER;
}
