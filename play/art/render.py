"""Draws the store icon (512 x 512) and feature graphic (1024 x 500) with headless Chrome.

Run from the project root: python3 play/art/render.py
"""
import math
import pathlib
import re
import subprocess
import tempfile

HERE = pathlib.Path(__file__).resolve().parent
ICON = HERE.parents[1] / "app/src/main/res/drawable/ic_launcher_waves.xml"


def icon():
    """The launcher icon's own waves, read from the app so the two never drift apart."""
    waves = re.findall(r'fillColor="(#\w+)"\s+android:pathData="([^"]+)"', ICON.read_text())
    paths = "".join(f'<path fill="{colour}" d="{d}"/>' for colour, d in waves)
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512"><rect width="512" height="512"/>{paths}</svg>'


def sheet(top, sway, length, phase, colour):
    points = " ".join(
        f"L{x},{top + sway * math.sin(x / length + phase) + sway * 0.45 * math.sin(x / length * 2.3 + phase * 1.7):.1f}"
        for x in range(-20, 1045, 8)
    )
    return f'<path d="M-20,520 {points} L1044,520 Z" fill="{colour}" filter="url(#lift)"/>'


def feature():
    boat = (
        '<g transform="translate(742 276) scale(1.15)" filter="url(#lift)">'
        '<path d="M0,-62 L-34,2 L2,2 Z" fill="#dfe8e7"/><path d="M0,-62 L36,0 L2,2 Z" fill="#8fb0b8"/>'
        '<path d="M-62,-2 L2,2 L0,40 L-36,40 Z" fill="#c3d6d9"/><path d="M62,-6 L2,2 L0,40 L38,40 Z" fill="#6f98a4"/></g>'
    )
    return f"""<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="500">
<defs>
<linearGradient id="sky" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#050d12"/><stop offset=".62" stop-color="#17333f"/></linearGradient>
<radialGradient id="glow"><stop offset="0" stop-color="#f1ddb8" stop-opacity=".32"/><stop offset="1" stop-color="#f1ddb8" stop-opacity="0"/></radialGradient>
<filter id="lift" x="-20%" y="-30%" width="140%" height="160%"><feDropShadow dx="0" dy="-3" stdDeviation="6" flood-color="#04090c" flood-opacity=".5"/></filter>
<filter id="paper" x="0" y="0" width="100%" height="100%"><feTurbulence type="fractalNoise" baseFrequency=".8" numOctaves="3" seed="4"/><feColorMatrix values="0 0 0 0 1  0 0 0 0 1  0 0 0 0 1  .5 0 0 0 -.2"/></filter>
</defs>
<rect width="1024" height="500" fill="url(#sky)"/>
<circle cx="818" cy="150" r="150" fill="url(#glow)"/><circle cx="818" cy="150" r="50" fill="#f1ddb8"/>
{sheet(268, 9, 120, 0.4, "#50899a")}{boat}{sheet(306, 10, 140, 2.1, "#366576")}{sheet(352, 11, 125, 3.9, "#2b5362")}
{sheet(402, 10, 150, 5.2, "#17333f")}{sheet(450, 9, 130, 1.2, "#0a202a")}
<rect width="1024" height="500" filter="url(#paper)" opacity=".16"/>
<g fill="#f2f3ee" font-family="Carlito, Calibri, sans-serif"><text x="80" y="126" font-size="100" font-weight="700" letter-spacing="-2">sip</text>
<text x="84" y="184" font-size="38" fill-opacity=".92">Less social media,</text><text x="84" y="228" font-size="38" fill-opacity=".92">a little at a time</text></g>
</svg>"""


def render(svg, name, width, height):
    with tempfile.TemporaryDirectory() as folder:
        page = pathlib.Path(folder, "page.html")
        page.write_text(f"<style>body{{margin:0;background:#000}}svg{{display:block}}</style>{svg}")
        subprocess.run(
            ["google-chrome", "--headless", "--hide-scrollbars", "--force-device-scale-factor=1", f"--user-data-dir={folder}/profile",
             f"--window-size={width},{height}", f"--screenshot={HERE / name}", page.as_uri()],
            check=True, stderr=subprocess.DEVNULL, timeout=50,
        )


if __name__ == "__main__":
    render(icon(), "icon-512.png", 512, 512)
    render(feature(), "feature-1024x500.png", 1024, 500)
