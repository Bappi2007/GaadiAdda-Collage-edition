#include "ble_frame_v1.h"
#include <string.h>

size_t ga_encode_scan_frame_v1(
    uint32_t seq,
    const uint8_t *uid_bytes,
    uint8_t uid_len,
    uint8_t *out_buf,
    size_t out_cap
) {
  if (!uid_bytes || !out_buf || uid_len == 0 || uid_len > GA_MAX_UID_LEN) {
    return 0;
  }
  size_t total = GA_FRAME_HEADER_LEN + uid_len;
  if (out_cap < total) {
    return 0;
  }
  out_buf[0] = GA_FRAME_VERSION_V1;
  out_buf[1] = GA_FRAME_TYPE_SCAN;
  out_buf[2] = (uint8_t)(seq & 0xFFu);
  out_buf[3] = (uint8_t)((seq >> 8) & 0xFFu);
  out_buf[4] = (uint8_t)((seq >> 16) & 0xFFu);
  out_buf[5] = (uint8_t)((seq >> 24) & 0xFFu);
  out_buf[6] = uid_len;
  memcpy(&out_buf[GA_FRAME_HEADER_LEN], uid_bytes, uid_len);
  return total;
}

int ga_decode_ack_frame_v1(
    const uint8_t *buf,
    size_t len,
    uint32_t *out_seq,
    uint8_t *out_result
) {
  if (!buf || !out_seq || !out_result || len != 7u) {
    return 0;
  }
  if (buf[0] != GA_FRAME_VERSION_V1 || buf[1] != GA_FRAME_TYPE_ACK) {
    return 0;
  }
  *out_seq =
      ((uint32_t)buf[2]) |
      ((uint32_t)buf[3] << 8) |
      ((uint32_t)buf[4] << 16) |
      ((uint32_t)buf[5] << 24);
  *out_result = buf[6];
  return 1;
}
