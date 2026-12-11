#!/usr/bin/env python3
"""生成「IG无水印」启动图标 v1.1：Instagram 风格（自己画的，不是官方素材）。

圆角方底 + 对角线渐变（左上紫 #833AB4 → 粉 #E1306C → 红 #FD1D1D →
右下橙 #FCAF45），上面是白色相机图形：圆角方框描边 + 中央圆形镜头描边 +
右上角小圆点。与抖音版同一套路：旧式图标（圆角方底 + 图形，各密度 PNG）
+ 圆形版 + 自适应前景（透明底、只有图形，落在中央安全区内）。
全部先在 4 倍画布上画，再用 LANCZOS 缩小，保证边缘平滑、小尺寸清晰。
"""
from PIL import Image, ImageDraw
import os

WHITE = (255, 255, 255, 255)
SS = 4                          # 超采样倍数
# 对角线渐变色标：(位置, RGB)
STOPS = [
    (0.00, (131, 58, 180)),     # #833AB4 紫（左上）
    (0.35, (225, 48, 108)),     # #E1306C 粉
    (0.65, (253, 29, 29)),      # #FD1D1D 红
    (1.00, (252, 175, 69)),     # #FCAF45 橙（右下）
]


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def gradient(size):
    """对角线渐变（左上紫 → 右下橙），返回 RGBA 图。"""
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    px = img.load()
    for y in range(size):
        for x in range(size):
            t = (x + y) / max(1, 2 * (size - 1))
            c = STOPS[-1][1]
            for (t0, c0), (t1, c1) in zip(STOPS, STOPS[1:]):
                if t0 <= t <= t1:
                    c = lerp(c0, c1, (t - t0) / max(1e-9, t1 - t0))
                    break
            px[x, y] = c + (255,)
    return img


def draw_glyph(d, s, big=False):
    """在 s×s 画布上画白色相机图形：圆角方框描边 + 圆形镜头描边 + 右上角小圆点。
    big=True 时图形放大（自适应前景用，仍在中央 66dp 安全区内）。"""
    side = (0.60 if big else 0.56) * s
    x0 = (s - side) / 2
    y0 = (s - side) / 2
    x1 = x0 + side
    y1 = y0 + side
    w = (0.058 if big else 0.055) * s          # 描边粗细
    r = 0.24 * side                             # 圆角半径
    d.rounded_rectangle([x0, y0, x1, y1], radius=r, outline=WHITE, width=int(w))
    cx = cy = s / 2
    lr = (0.14 if big else 0.13) * s            # 镜头圆半径
    d.ellipse([cx - lr, cy - lr, cx + lr, cy + lr], outline=WHITE, width=int(w))
    dx = x0 + 0.78 * side                        # 右上角小圆点圆心
    dy = y0 + 0.22 * side
    dr = 0.038 * s
    d.ellipse([dx - dr, dy - dr, dx + dr, dy + dr], fill=WHITE)


def rounded_mask(size, radius):
    mask = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(mask)
    d.rounded_rectangle([0, 0, size - 1, size - 1], radius=radius, fill=255)
    return mask


def master_legacy():
    s = 768 * SS
    img = gradient(s)
    img.putalpha(rounded_mask(s, int(0.22 * s)))
    d = ImageDraw.Draw(img)
    draw_glyph(d, s)
    return img.resize((768, 768), Image.LANCZOS)


def master_round():
    s = 768 * SS
    img = gradient(s)
    mask = Image.new("L", (s, s), 0)
    d0 = ImageDraw.Draw(mask)
    d0.ellipse([0, 0, s - 1, s - 1], fill=255)
    img.putalpha(mask)
    d = ImageDraw.Draw(img)
    draw_glyph(d, s)
    return img.resize((768, 768), Image.LANCZOS)


def master_foreground():
    s = 768 * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    draw_glyph(d, s, big=True)
    return img.resize((768, 768), Image.LANCZOS)


def main():
    root = os.path.expanduser("~/workspace/tools/instagram-apk/src/res")
    legacy = master_legacy()
    round_ = master_round()
    fg = master_foreground()
    densities = {  # 目录: (旧式图标边长, 自适应前景边长=108dp)
        "mipmap-mdpi": (48, 108),
        "mipmap-hdpi": (72, 162),
        "mipmap-xhdpi": (96, 216),
        "mipmap-xxhdpi": (144, 324),
        "mipmap-xxxhdpi": (192, 432),
    }
    for dirname, (icon_px, fg_px) in densities.items():
        dpath = os.path.join(root, dirname)
        os.makedirs(dpath, exist_ok=True)
        legacy.resize((icon_px, icon_px), Image.LANCZOS).save(
            os.path.join(dpath, "ic_launcher.png"))
        round_.resize((icon_px, icon_px), Image.LANCZOS).save(
            os.path.join(dpath, "ic_launcher_round.png"))
        fg.resize((fg_px, fg_px), Image.LANCZOS).save(
            os.path.join(dpath, "ic_launcher_foreground.png"))
        print(dirname, "ok")
    os.makedirs(os.path.join(root, "mipmap-anydpi-v26"), exist_ok=True)
    os.makedirs(os.path.join(root, "values"), exist_ok=True)
    print("done")


if __name__ == "__main__":
    main()
