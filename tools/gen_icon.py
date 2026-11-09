import os
from PIL import Image, ImageDraw

ROOT = os.path.normpath(os.path.join(os.path.dirname(__file__), '..', 'app', 'res'))


def make(size, path):
    img = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    m = max(2, size // 24)
    d.rounded_rectangle([m, m, size - m, size - m], radius=size // 5, fill=(30, 150, 90, 255))
    w = size // 8
    cx = size // 2
    # 箭头杆
    d.rectangle([cx - w // 2, size // 5, cx + w // 2, size // 2], fill=(255, 255, 255, 255))
    # 箭头头
    d.polygon([(cx - w, size // 2 - 2), (cx + w, size // 2 - 2), (cx, int(size * 0.72))],
              fill=(255, 255, 255, 255))
    # 底部托盘
    ty = int(size * 0.78)
    d.rectangle([int(size * 0.22), ty, int(size * 0.78), ty + max(3, size // 16)],
                fill=(255, 255, 255, 255))
    img.save(path)


sizes = {'mipmap-mdpi': 48, 'mipmap-hdpi': 72, 'mipmap-xhdpi': 96,
         'mipmap-xxhdpi': 144, 'mipmap-xxxhdpi': 192}
for d_, s in sizes.items():
    p = os.path.join(ROOT, d_)
    os.makedirs(p, exist_ok=True)
    make(s, os.path.join(p, 'ic_launcher.png'))
print('icons done')
