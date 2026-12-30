"""Writes the SSTV test signals of the audio check and of the decoder's golden vectors (ADR-0063).

The card is drawn here, so that it is free of rights and personal data: colour bars, a grey ramp, fine
vertical lines and the name of the mode. PySSTV renders the signals at 16 kHz, the rate of the radio's
audio, as 16-bit mono WAV, without VOX tones or FSK ID. Its dithering is random, so it is seeded.
Robot 72 and scan lines without a VIS code, which PySSTV lacks, are added below, for these tests only.

The encoder's vectors (roadmap 6.2a) are PySSTV's signal of a pattern in each mode, before quantization, so that
the Swift encoder can be compared sample by sample. The colours go in as YCbCr of the formula below, as the Swift
encoder converts them, instead of Pillow's integer tables: PySSTV is the oracle for the signal, not for the colours.

Usage: signals.py cards <output directory>     the cards and their full signals (audio check)
       signals.py vectors <output directory>   the inputs of the golden vectors
       signals.py encoder <output file>        the golden vectors of the encoder, as JSON
"""

import json
import math
import random
import struct
import sys
import wave
from itertools import chain
from pathlib import Path

from PIL import Image, ImageDraw
from pysstv.color import PD120, PD180, MartinM1, Robot36, ScottieS1
from pysstv.sstv import (FREQ_BLACK, FREQ_SYNC, FREQ_VIS_BIT0, FREQ_VIS_BIT1, FREQ_VIS_START, FREQ_WHITE,
                         MSEC_VIS_BIT, MSEC_VIS_START, MSEC_VIS_SYNC, SSTV, byte_to_freq)

SAMPLE_RATE = 16000
MODES = {"robot36": Robot36, "martin1": MartinM1, "scottie1": ScottieS1, "pd120": PD120, "pd180": PD180}
BARS = [(255, 255, 255), (255, 255, 0), (0, 255, 255), (0, 255, 0), (255, 0, 255), (255, 0, 0), (0, 0, 255),
        (0, 0, 0)]


class Robot72(Robot36):
    """Robot 72: both colour channels on every line, V before U, as Robot36's decoder reads them."""

    VIS_CODE = 0x0C
    Y_SCAN = 138
    C_SCAN = 69

    def encode_line(self, line):
        pixels = [self.yuv[col, line] for col in range(self.WIDTH)]
        y_pixel_time = self.Y_SCAN / self.WIDTH
        uv_pixel_time = self.C_SCAN / self.WIDTH
        return chain(
            [(FREQ_BLACK, self.SYNC_PORCH)],
            ((byte_to_freq(p[0]), y_pixel_time) for p in pixels),
            [(FREQ_BLACK, self.INTER_CH_GAP), (FREQ_VIS_START, self.PORCH)],
            ((byte_to_freq(p[2]), uv_pixel_time) for p in pixels),
            [(FREQ_WHITE, self.INTER_CH_GAP), (FREQ_VIS_START, self.PORCH)],
            ((byte_to_freq(p[1]), uv_pixel_time) for p in pixels))


class Robot36Header(Robot36):
    """Robot 36 behind a header that is given bit by bit: the start bit, the VIS code and its parity."""

    def __init__(self, image, bits, start=FREQ_SYNC):
        super().__init__(image, SAMPLE_RATE, 16)
        self.vis_bits = bits
        self.start = start

    def gen_freq_bits(self):
        yield FREQ_VIS_START, MSEC_VIS_START
        yield FREQ_SYNC, MSEC_VIS_SYNC
        yield FREQ_VIS_START, MSEC_VIS_START
        yield self.start, MSEC_VIS_BIT
        for frequency in self.vis_bits:
            yield frequency, MSEC_VIS_BIT
        yield FREQ_SYNC, MSEC_VIS_BIT
        yield from self.gen_image_tuples()


def vis_bits(code):
    """The seven bits of a VIS code, least significant first, and its even parity bit, as frequencies."""
    bits = [(code >> i) & 1 for i in range(7)] + [bin(code).count("1") % 2]
    return [FREQ_VIS_BIT1 if bit else FREQ_VIS_BIT0 for bit in bits]


class RawLines(SSTV):
    """Scan lines of a length no mode has, without a VIS code: a sync pulse of 9 ms and a grey ramp."""

    def __init__(self, line_msec, lines):
        super().__init__(None, SAMPLE_RATE, 16)
        self.line_msec = line_msec
        self.lines = lines

    def gen_freq_bits(self):
        pixels = 64
        for _ in range(self.lines):
            yield FREQ_SYNC, 9
            for x in range(pixels):
                yield FREQ_BLACK + (FREQ_WHITE - FREQ_BLACK) * x / (pixels - 1), (self.line_msec - 9) / pixels


def card(width, height, name):
    image = Image.new("RGB", (width, height))
    draw = ImageDraw.Draw(image)
    bars = height // 2
    for i, colour in enumerate(BARS):
        draw.rectangle([i * width // len(BARS), 0, (i + 1) * width // len(BARS) - 1, bars - 1], fill=colour)
    ramp = height // 4
    for x in range(width):
        grey = round(255 * x / (width - 1))
        draw.line([x, bars, x, bars + ramp - 1], fill=(grey, grey, grey))
    # Lines one, two and four pixels wide, which show how sharp the image stays.
    for x in range(width):
        on = (x // (1 if x < width // 3 else 2 if x < 2 * width // 3 else 4)) % 2
        draw.line([x, bars + ramp, x, height - 1], fill=(255, 255, 255) if on else (0, 0, 0))
    draw.rectangle([4, 4, 8 + 8 * len(name), 18], fill=(0, 0, 0))
    draw.text((8, 6), name, fill=(255, 255, 255))
    return image


def samples(mode, name, rate=SAMPLE_RATE):
    """The signal of a card in a mode as floats between -1 and 1, rendered at `rate`."""
    random.seed(0)
    return [s / 32768 for s in mode(card(mode.WIDTH, mode.HEIGHT, name), rate, 16).gen_samples()]


def write(path, values, level_db=-6):
    """Writes floats as 16 kHz 16-bit mono WAV, scaled to a peak at `level_db` dBFS."""
    peak = max(1e-9, max(abs(v) for v in values))
    factor = 32767 * 10 ** (level_db / 20) / peak
    pcm = [max(-32768, min(32767, round(v * factor))) for v in values]
    with wave.open(str(path), "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)
        wav.setframerate(SAMPLE_RATE)
        wav.writeframes(struct.pack(f"<{len(pcm)}h", *pcm))


def seconds(values, start, end):
    return values[round(start * SAMPLE_RATE):round(end * SAMPLE_RATE)]


def noisy(values, sigma):
    rng = random.Random(1)
    return [v + rng.gauss(0, sigma) for v in values]


def cards(out):
    for name, mode in MODES.items():
        image = card(mode.WIDTH, mode.HEIGHT, name)
        image.save(out / f"{name}.png")
        random.seed(0)
        mode(image, SAMPLE_RATE, 16).write_wav(str(out / f"{name}.wav"))


def vectors(out):
    """Short inputs, so that the vectors stay small: 6 s of each mode, one complete Robot 36 image, and the cases
    that reach the other paths of the decoder."""
    robot36 = samples(Robot36, "robot36")
    write(out / "robot36_complete.wav", robot36 + [0.0] * (SAMPLE_RATE // 2))
    for name, mode in [("martin1", MartinM1), ("scottie1", ScottieS1), ("pd120", PD120), ("pd180", PD180),
                       ("robot72", Robot72)]:
        write(out / f"{name}.wav", seconds(samples(mode, name), 0, 6))
    # Without the VIS code: the mode is found by the distance of the sync pulses.
    write(out / "robot36_without_vis.wav", seconds(robot36, 3, 9))
    # Some noise, and so much that the VIS code is lost.
    write(out / "robot36_noise.wav", noisy(seconds(robot36, 0, 6), 0.2))
    write(out / "robot36_strong_noise.wav", noisy(seconds(robot36, 0, 6), 0.5))
    # The sender's clock runs fast: the lines slant unless the decoder corrects them.
    write(out / "robot36_drift.wav", seconds(samples(Robot36, "robot36", SAMPLE_RATE + 8), 0, 6))
    # Headers the decoder refuses: a code no mode has, a bit at no bit's frequency, a start bit at the wrong one.
    # (A wrong stop bit is not found: the first sync pulse of the image, right after it, ends the header.)
    robot36_card = card(Robot36.WIDTH, Robot36.HEIGHT, "robot36")
    for name, header in [("vis_unknown", Robot36Header(robot36_card, vis_bits(1))),
                         ("vis_broken_bit", Robot36Header(robot36_card, [1700] + vis_bits(8)[1:])),
                         ("vis_broken_start", Robot36Header(robot36_card, vis_bits(8), start=1400))]:
        random.seed(0)
        write(out / f"{name}.wav", seconds([s / 32768 for s in header.gen_samples()], 0, 3))
    # An image of Robot 36 that Scottie 1 interrupts, and Martin 1 after a pause, without VIS: the lines before
    # the fifth sync pulse are extrapolated.
    write(out / "robot36_interrupted.wav", seconds(robot36, 0, 2.5) + seconds(samples(ScottieS1, "scottie1"), 3, 6))
    write(out / "martin1_after_pause.wav", [0.0] * SAMPLE_RATE + seconds(samples(MartinM1, "martin1"), 3, 8))
    # No sync pulse for longer than the decoder keeps: it still shows lines, and makes room.
    write(out / "tone.wav", [math.sin(2 * math.pi * 1900 * i / SAMPLE_RATE) for i in range(8 * SAMPLE_RATE)])
    write(out / "raw_short.wav", [s / 32768 for s in RawLines(100, 30).gen_samples()])
    write(out / "raw_long.wav", [s / 32768 for s in RawLines(200, 15).gen_samples()])
    write(out / "noise.wav", noisy([0.0] * (3 * SAMPLE_RATE), 0.3))


def pattern(x, y):
    """A colour for every pixel that only needs integers, so that Swift draws the same image."""
    return (x * 7 + y * 3) % 256, (x * y) % 256, (x + 5 * y) % 256


def ycbcr(r, g, b):
    """JPEG's YCbCr (ITU-T T.871), rounded half up and clamped; Swift computes it in the same order."""
    y = 0.299 * r + 0.587 * g + 0.114 * b
    cb = 128 - 0.168736 * r - 0.331264 * g + 0.5 * b
    cr = 128 + 0.5 * r - 0.418688 * g - 0.081312 * b
    return tuple(min(255, max(0, math.floor(v + 0.5))) for v in (y, cb, cr))


class Prepared:
    """An image that PySSTV converts to RGB or to YCbCr: the YCbCr of the formula above, not of Pillow."""

    def __init__(self, width, height):
        rgb = [pattern(x, y) for y in range(height) for x in range(width)]
        self.rgb = Image.new("RGB", (width, height))
        self.rgb.putdata(rgb)
        self.ycbcr = Image.new("YCbCr", (width, height))
        self.ycbcr.putdata([ycbcr(*p) for p in rgb])

    def convert(self, mode):
        return {"RGB": self.rgb, "YCbCr": self.ycbcr}[mode]


ENCODER_STRIDE = 997


def encoder(path):
    """Each mode's signal of the pattern: how many samples, and every 997th of them, from the first on."""
    modes = []
    for name, mode in MODES.items():
        values = list(mode(Prepared(mode.WIDTH, mode.HEIGHT), SAMPLE_RATE, 16).gen_values())
        modes.append({"mode": name, "count": len(values),
                      "samples": [round(v, 9) for v in values[::ENCODER_STRIDE]]})
    document = {"source": "PySSTV 0.5.10, tools/sstv-vectors/signals.py", "sampleRate": SAMPLE_RATE,
                "stride": ENCODER_STRIDE, "modes": modes}
    path.write_text(json.dumps(document, separators=(",", ":")) + "\n")


def main():
    task, out = sys.argv[1], Path(sys.argv[2])
    if task == "encoder":
        encoder(out)
        return
    out.mkdir(parents=True, exist_ok=True)
    {"cards": cards, "vectors": vectors}[task](out)


if __name__ == "__main__":
    main()
