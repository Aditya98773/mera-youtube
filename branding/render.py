"""Run with Python 3, Pillow and resvg-py. Optional argument: original square logo image."""
from pathlib import Path
from io import BytesIO
import sys
from PIL import Image
from resvg_py import svg_to_bytes

root = Path(__file__).resolve().parent
def render(svg):
    return Image.open(BytesIO(svg_to_bytes(svg_string=svg))).convert('RGBA')

logo = Image.open(sys.argv[1]).convert('RGBA') if len(sys.argv) > 1 else render((root / 'mera-youtube.svg').read_text())
word = render('''<svg xmlns="http://www.w3.org/2000/svg" width="800" height="320" viewBox="0 0 800 320">
<text x="400" y="194" font-family="Arial, sans-serif" font-weight="bold" font-size="100" text-anchor="middle" fill="white">Mera<tspan fill="#ff4d18"> Youtube</tspan></text></svg>''')

def scale(image, width):
    return image.resize((width, round(width * image.height / image.width)), Image.Resampling.LANCZOS)

for bucket, factor in [('mdpi', 1), ('hdpi', 1.5), ('xhdpi', 2), ('xxhdpi', 3), ('xxxhdpi', 4)]:
    def px(n): return round(n * factor)
    for module in ['app', 'phone']:
        res = root.parent / module / 'src/main/res'
        drawable = res / ('drawable-' + bucket)
        for name, size, mark in [('logo_mark',32,32), ('ic_launcher_foreground',108,64), ('splash_logo',288,174), ('ic_launcher',48,44), ('ic_launcher_round',48,44)]:
            legacy = name in ('ic_launcher', 'ic_launcher_round')
            canvas = Image.new('RGBA', (px(size),px(size)), 'black' if legacy else (0,0,0,0))
            delta = (px(size) - px(mark)) // 2
            canvas.alpha_composite(scale(logo,px(mark)), (delta,delta))
            canvas.save((res / ('mipmap-' + bucket) if legacy else drawable) / (name+'.png'))
        scale(word,px(200)).save(drawable / 'splash_branding.png')
        if module == 'app':
            banner = Image.new('RGBA',(px(320),px(180)),'black')
            banner.alpha_composite(scale(logo,px(110)),(px(105),px(6)))
            banner.alpha_composite(scale(word,px(180)),(px(70),px(103)))
            banner.save(drawable / 'banner.png')
