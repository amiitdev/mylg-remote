#!/usr/bin/env python3
"""Generate the MyLG Remote launcher icon at every Android density.

Pure PIL, no external assets. Regenerate with:
    python3 tools/make_icon.py
"""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
SIZES = {
    "mdpi": 48, "hdpi": 72, "xhdpi": 96,
    "xxhdpi": 144, "xxxhdpi": 192,
}


def make(size: int) -> Image.Image:
    s = 1024  # supersample for smooth edges
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    # rounded-square background with a rich red vertical gradient
    grad = Image.new("RGBA", (s, s))
    gd = ImageDraw.Draw(grad)
    top, bottom = (255, 72, 61), (172, 12, 24)
    for y in range(s):
        f = y / (s - 1)
        col = tuple(int(top[i] + (bottom[i] - top[i]) * f) for i in range(3)) + (255,)
        gd.line((0, y, s, y), fill=col)

    mask = Image.new("L", (s, s), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, s - 1, s - 1), radius=235, fill=255)
    img.paste(grad, (0, 0), mask)

    # soft top-left highlight for depth
    glow = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    ImageDraw.Draw(glow).ellipse((-180, -260, 700, 430), fill=(255, 255, 255, 44))
    glow = glow.filter(ImageFilter.GaussianBlur(110))
    img = Image.alpha_composite(img, glow)

    d = ImageDraw.Draw(img)

    # LG-inspired centre mark: white "LG" with a gentle shadow
    font = ImageFont.truetype(FONT, 470)
    text = "LG"
    box = d.textbbox((0, 0), text, font=font)
    w, h = box[2] - box[0], box[3] - box[1]
    x = (s - w) / 2 - box[0]
    y = (s - h) / 2 - h * 0.06 - box[1]
    d.text((x + 9, y + 13), text, font=font, fill=(90, 0, 0, 110))
    d.text((x, y), text, font=font, fill=(255, 255, 255, 255))

    # three tiny "remote" keys underneath
    cy = int(s * 0.79)
    for i, dx in enumerate((-118, 0, 118)):
        d.ellipse((s // 2 + dx - 24, cy - 24, s // 2 + dx + 24, cy + 24),
                  fill=(255, 255, 255, 235 if i == 1 else 170))
    return img.resize((size, size), Image.Resampling.LANCZOS)


def main() -> None:
    for density, px in SIZES.items():
        out = ROOT / "res" / f"mipmap-{density}"
        out.mkdir(parents=True, exist_ok=True)
        target = out / "ic_launcher.png"
        make(px).save(target)
        print(f"wrote {target.relative_to(ROOT)} ({px}px)")
    # Larger copy for README / GitHub preview
    docs = ROOT / "docs"
    docs.mkdir(parents=True, exist_ok=True)
    make(512).save(docs / "icon.png")
    print("wrote docs/icon.png (512px)")


if __name__ == "__main__":
    main()
