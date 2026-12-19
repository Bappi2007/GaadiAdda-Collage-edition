#ifndef GAADIADDA_READER_DRIVER_H
#define GAADIADDA_READER_DRIVER_H

#include <stdint.h>

/*
 * Abstract RFID reader driver interface.
 * Implement a real driver ONLY after identifying the actual reader model,
 * card frequency/protocol, pins, and logic levels (see docs/HARDWARE.md).
 * Never write to or alter college ID cards. Never persist or log raw UIDs.
 */
typedef struct {
  int (*init)(void);
  /* Returns UID length (1..10) when a new card is read, 0 if none, <0 on error. */
  int (*poll_uid)(uint8_t *out_uid, uint8_t max_len);
  void (*clear_transient)(void);
} ga_reader_driver_t;

const ga_reader_driver_t *ga_mock_reader_driver(void);

#endif
