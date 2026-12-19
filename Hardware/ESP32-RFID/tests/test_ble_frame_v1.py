"""Host-side verification of BLE GATT binary frame v1 contract (docs/HARDWARE.md)."""
import struct
import unittest

VERSION_V1 = 1
TYPE_SCAN = 1
TYPE_ACK = 2
HEADER_SIZE = 7
MAX_UID_LEN = 10


def encode_scan(seq: int, uid_bytes: bytes) -> bytes:
    if not (1 <= len(uid_bytes) <= MAX_UID_LEN):
        raise ValueError("uid length must be 1..10")
    return struct.pack("<BBIB", VERSION_V1, TYPE_SCAN, seq, len(uid_bytes)) + uid_bytes


def decode_scan(frame: bytes):
    if len(frame) < HEADER_SIZE + 1:
        raise ValueError("frame too short")
    version, ftype, seq, uid_len = struct.unpack("<BBIB", frame[:HEADER_SIZE])
    if version != VERSION_V1:
        raise ValueError("bad version")
    if ftype != TYPE_SCAN:
        raise ValueError("bad type")
    if not (1 <= uid_len <= MAX_UID_LEN) or len(frame) != HEADER_SIZE + uid_len:
        raise ValueError("length mismatch")
    return seq, frame[HEADER_SIZE:]


def encode_ack(seq: int, result: int) -> bytes:
    return struct.pack("<BBIB", VERSION_V1, TYPE_ACK, seq, result)


class TestBleFrameV1(unittest.TestCase):
    def test_roundtrip_leading_zero_uid(self):
        uid = bytes.fromhex("00a1b2c3")
        raw = encode_scan(7, uid)
        self.assertEqual(len(raw), 11)
        seq, decoded = decode_scan(raw)
        self.assertEqual(seq, 7)
        self.assertEqual(decoded.hex(), "00a1b2c3")

    def test_max_uid_length_within_ble_payload(self):
        uid = bytes(range(10))
        raw = encode_scan(0xFFFFFFFF, uid)
        self.assertEqual(len(raw), 17)
        seq, decoded = decode_scan(raw)
        self.assertEqual(seq, 0xFFFFFFFF)
        self.assertEqual(decoded, uid)

    def test_rejects_malformed_frames(self):
        with self.assertRaises(ValueError):
            decode_scan(b"\x01\x01\x00")
        with self.assertRaises(ValueError):
            decode_scan(encode_scan(1, b"\x04\xaa") + b"\xff")
        with self.assertRaises(ValueError):
            encode_scan(1, b"")
        with self.assertRaises(ValueError):
            encode_scan(1, b"\x00" * 11)

    def test_ack_encoding(self):
        ack = encode_ack(42, 0)
        self.assertEqual(len(ack), 7)
        version, ftype, seq, result = struct.unpack("<BBIB", ack)
        self.assertEqual((version, ftype, seq, result), (1, 2, 42, 0))


if __name__ == "__main__":
    unittest.main(verbosity=2)
