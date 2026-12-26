"""FitPro 1 frame maths for the elliptical. Builds and parses bytes only; it cannot talk to hardware."""
import math

FORBIDDEN = {9, 56}  # Update, EnterBootloader: firmware operations
# name: (field id, bytes, kind)
FIELDS = {
    "Grade": (1, 2, "grade"), "Resistance": (2, 2, "resistance"), "Watts": (3, 2, "int"),
    "Rpm": (5, 2, "int"), "WorkoutMode": (12, 1, "int"), "ActualKph": (16, 2, "speed"),
    "ActualIncline": (17, 2, "grade"), "ActualResistance": (18, 2, "int"),
    "CurrentTime": (20, 4, "int"), "MaxGrade": (27, 2, "grade"), "MinGrade": (28, 2, "grade"),
    "MaxResistanceLevel": (42, 1, "int"),
}

def frame(device, command, content=b""):
    if command in FORBIDDEN:
        raise ValueError("firmware command refused")
    b = bytes([device, len(content) + 4, command]) + bytes(content)
    if len(b) + 1 > 64:
        raise ValueError("frame too long")
    return b + bytes([sum(b) & 0xFF])

def read_frame(device, names):
    ids = [FIELDS[n][0] for n in names]
    mask = bytearray(max(ids) // 8 + 1)
    for i in ids:
        mask[i // 8] |= 1 << (i % 8)
    return frame(device, 2, bytes([0, len(mask)]) + mask)

def encode_resistance(level, max_level):
    if not 1 <= level <= max_level:
        raise ValueError("level outside machine limits")
    step = 10000 / max_level
    return int(max(0.0, int(level * step) - step * 0.1)).to_bytes(2, "little")

def decode_resistance(raw, max_level):
    return round(int.from_bytes(raw, "little") / (10000 / max_level))

def parse(reply, names, max_level=None):
    reply = bytes(reply)
    if len(reply) >= 2:
        reply = reply[:reply[1]]  # USB reports arrive padded to 64 bytes
    if len(reply) < 5 or reply[1] != len(reply) or sum(reply[:-1]) & 0xFF != reply[-1]:
        raise ValueError("bad frame")
    if reply[3] != 2:
        raise ValueError(f"status {reply[3]}")
    fields = sorted((FIELDS[n] + (n,) for n in names))
    if len(reply) != 5 + sum(f[1] for f in fields):
        raise ValueError("length does not match requested fields")
    out, p = {}, 4
    for _, size, kind, name in fields:
        raw = reply[p:p + size]; p += size
        if kind == "resistance":
            out[name] = decode_resistance(raw, max_level) if max_level else raw.hex()
        elif kind == "grade":
            out[name] = int.from_bytes(raw, "little", signed=True) / 100
        else:
            out[name] = int.from_bytes(raw, "little") / (100 if kind == "speed" else 1)
    return out

if __name__ == "__main__":
    assert read_frame(4, ["ActualKph", "ActualIncline"]).hex(" ") == "04 09 02 00 03 00 00 03 15"
    assert read_frame(4, ["ActualKph"]).hex(" ") == "04 09 02 00 03 00 00 01 13"
    assert parse(bytes.fromhex("0407020200000f"), ["ActualKph"]) == {"ActualKph": 0.0}
    assert parse(bytes.fromhex("0407020200000f") + bytes(57), ["ActualKph"]) == {"ActualKph": 0.0}
    for top in range(1, 101):
        for lvl in range(1, top + 1):
            assert decode_resistance(encode_resistance(lvl, top), top) == lvl, (lvl, top)
    for c in FORBIDDEN:
        try: frame(2, c)
        except ValueError: pass
        else: raise AssertionError("firmware command allowed")
    print("ok; level 7 of 26 =", int.from_bytes(encode_resistance(7, 26), "little"))
    print("limits:", read_frame(6, ["MaxGrade", "MinGrade", "MaxResistanceLevel"]).hex(" "))
    print("live:  ", read_frame(6, ["Watts", "Rpm", "WorkoutMode", "ActualKph", "ActualIncline", "ActualResistance"]).hex(" "))
