"""Writes a test card and its SSTV signal for each mode of the audio check (ADR-0063, roadmap 6.0).

The card is drawn here, so that it is free of rights and personal data: colour bars, a grey ramp, fine
vertical lines and the name of the mode. PySSTV renders the signal at 16 kHz, the rate of the radio's
audio, as 16-bit mono WAV, without VOX tones or FSK ID. Its dithering is random, so it is seeded.

Usage: signals.py <output directory>
"""

import random
import sys
from pathlib import Path

from PIL import Image, ImageDraw
from pysstv.color import PD120, PD180, MartinM1, Robot36, ScottieS1

SAMPLE_RATE = 16000
MODES = {"robot36": Robot36, "martin1": MartinM1, "scottie1": ScottieS1, "pd120": PD120, "pd180": PD180}
BARS = [(255, 255, 255), (255, 255, 0), (0, 255, 255), (0, 255, 0), (255, 0, 255), (255, 0, 0), (0, 0, 255),
        (0, 0, 0)]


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


def main():
    out = Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)
    for name, mode in MODES.items():
        image = card(mode.WIDTH, mode.HEIGHT, name)
        image.save(out / f"{name}.png")
        random.seed(0)
        mode(image, SAMPLE_RATE, 16).write_wav(str(out / f"{name}.wav"))


if __name__ == "__main__":
    main()
