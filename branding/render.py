#!/usr/bin/env python3
"""Renders the Mera Youtube branding SVGs (which embed sharmas-tube-logo.png) into Android PNG assets
using headless Brave/Chrome.

Run from the repo root:  python3 branding/render.py
"""
import os
import subprocess

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app/src/main/res")
BRAND = os.path.join(ROOT, "branding")
BROWSER = "/Applications/Brave Browser.app/Contents/MacOS/Brave Browser"

DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}

# (svg, resource dir prefix, file name, width dp, height dp, transparent)
ASSETS = [
    ("sharmas-tube-banner.svg", "drawable", "banner.png", 320, 180, False),                         # TV launcher banner
    ("sharmas-tube-icon.svg", "mipmap", "ic_launcher.png", 48, 48, True),                            # legacy launcher icon
    ("sharmas-tube-icon.svg", "mipmap", "ic_launcher_round.png", 48, 48, True),
    ("sharmas-tube-icon-foreground.svg", "drawable", "ic_launcher_foreground.png", 108, 108, True),  # adaptive icon layer
    ("sharmas-tube-splash.svg", "drawable", "splash_logo.png", 288, 288, True),                      # Android 12+ splash icon
    ("sharmas-tube-mark.svg", "drawable", "logo_mark.png", 32, 32, True),                            # in-app header mark
    ("sharmas-tube-wordmark.svg", "drawable", "splash_branding.png", 200, 80, True),                 # splash wordmark
]


def render(svg_name: str, out: str, w: int, h: int, transparent: bool) -> None:
    with open(os.path.join(BRAND, svg_name)) as f:
        svg = f.read()
    html = (
        "<!doctype html><html><head><style>"
        "html,body{margin:0;padding:0;background:transparent;overflow:hidden}"
        f"svg{{display:block;width:{w}px;height:{h}px}}"
        "</style></head><body>" + svg + "</body></html>"
    )
    # Written next to the SVGs so their relative <image href="sharmas-tube-logo.png"> resolves.
    page = os.path.join(BRAND, ".render.html")
    with open(page, "w") as t:
        t.write(html)
    os.makedirs(os.path.dirname(out), exist_ok=True)
    cmd = [
        BROWSER, "--headless=new", "--disable-gpu", "--hide-scrollbars", "--allow-file-access-from-files",
        "--force-device-scale-factor=1", f"--window-size={w},{h}", "--virtual-time-budget=3000",
        f"--screenshot={out}", "file://" + page,
    ]
    if transparent:
        cmd.insert(2, "--default-background-color=00000000")
    subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    os.unlink(page)
    print(f"{out}  {w}x{h}")


def main() -> None:
    for svg, kind, name, wdp, hdp, transparent in ASSETS:
        for bucket, scale in DENSITIES.items():
            out = os.path.join(RES, f"{kind}-{bucket}", name)
            render(svg, out, round(wdp * scale), round(hdp * scale), transparent)
    # Store-style 512px icon and a full-size banner preview for reference
    render("sharmas-tube-icon.svg", os.path.join(BRAND, "sharmas-tube-icon-512.png"), 512, 512, True)
    render("sharmas-tube-banner.svg", os.path.join(BRAND, "sharmas-tube-banner-1920.png"), 1920, 1080, False)


if __name__ == "__main__":
    main()
