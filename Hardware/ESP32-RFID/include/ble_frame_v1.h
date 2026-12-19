#ifndef GAADIADDA_BLE_FRAME_V1_H
#define GAADIADDA_BLE_FRAME_V1_H

#include <stddef.h>
#include <stdint.h>

#define GA_BLE_SERVICE_UUID     "8b4d1000-79a1-46bc-9c8c-9d90a9c78001"
#define GA_BLE_SCAN_CHAR_UUID   "8b4d1001-79a1-46bc-9c8c-9d90a9c78001"
#define GA_BLE_ACK_CHAR_UUID    "8b4d1002-79a1-46bc-9c8c-9d90a9c78001"
#define GA_BLE_STATUS_CHAR_UUID "8b4d1003-79a1-46bc-9c8c-9d90a9c78001"

#define GA_FRAME_VERSION_V1     1u
#define GA_FRAME_TYPE_SCAN      1u
#define GA_FRAME_TYPE_ACK       2u
#define GA_FRAME_HEADER_LEN     7u
#define GA_MAX_UID_LEN          10u
#define GA_MAX_SCAN_FRAME_LEN   (GA_FRAME_HEADER_LEN + GA_MAX_UID_LEN)

#define GA_ACK_ACCEPTED         0u
#define GA_ACK_RETRY            1u
#define GA_ACK_REJECT           2u

/* Encode SCAN frame v1 into out_buf (size >= GA_MAX_SCAN_FRAME_LEN). Returns length or 0 on error. */
size_t ga_encode_scan_frame_v1(
    uint32_t seq,
    const uint8_t *uid_bytes,
    uint8_t uid_len,
    uint8_t *out_buf,
    size_t out_cap
);

/* Decode ACK frame v1. Returns 1 on valid ACK, 0 on malformed. */
int ga_decode_ack_frame_v1(
    const uint8_t *buf,
    size_t len,
    uint32_t *out_seq,
    uint8_t *out_result
);

#endif
