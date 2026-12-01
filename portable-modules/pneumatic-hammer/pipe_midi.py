#!/usr/bin/env python3
"""Build a short note-block arrangement from the local Spiderbait intro's onset grid."""
from pathlib import Path
import struct

# Intro measured with a 0.483 s pulse. Guitar onsets are MIDI channel 1, drum cues channel 10.
# The notes are a compact note-block arrangement of the intro without sampled song audio.
guitar = [(0, 50, 100), (240, 48, 62), (480, 50, 104), (720, 54, 91),
          (960, 50, 56), (1200, 50, 99), (1440, 50, 62), (1680, 53, 105),
          (1920, 50, 59), (2160, 54, 94), (2400, 50, 102), (2640, 55, 62),
          (2880, 50, 64), (3120, 53, 105), (3360, 50, 58), (3600, 54, 104)]


def variable_length(value):
    encoded = [value & 127]
    while value >> 7:
        value >>= 7
        encoded.insert(0, 128 | (value & 127))
    return bytes(encoded)


events = [(0, b'\xff\x51\x03' + (483000).to_bytes(3, 'big')), (0, bytes([0xc0, 29]))]
for tick, note, velocity in guitar:
    events.extend([(tick, bytes([0x90, note, velocity])), (tick + 105, bytes([0x80, note, 0]))])
for beat in range(8):
    tick = beat * 480
    note = 36 if beat % 2 == 0 else 38
    events.extend([(tick, bytes([0x99, note, 84])), (tick + 80, bytes([0x89, note, 0]))])
events.append((3840, b'\xff\x2f\x00'))

previous = 0
track = bytearray()
for tick, message in sorted(events, key=lambda event: event[0]):
    track.extend(variable_length(tick - previous) + message)
    previous = tick
midi = struct.pack('>4sIHHH4sI', b'MThd', 6, 0, 1, 480, b'MTrk', len(track)) + track
output = Path(__file__).parent / 'src/main/resources/assets/pneumatic_hammer/music/black_betty_pipe.mid'
output.write_bytes(midi)
