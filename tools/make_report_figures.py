# -*- coding: utf-8 -*-
"""
把 docs/figures 下的设计图（SVG）渲染成插入 Word 用的 PNG。

背景：se_diagram 产出的 SVG 以 pt 为用户单位，若按版心宽度（约 15cm）直接插入，
图内 10pt 的文字会被缩放到 5~8pt，打印后几乎不可读。
本脚本做三件事：
  1. 修正个别图 viewBox 小于实际内容的截断问题
  2. 按目标插入宽度反算字号放大倍数，保证落地字号 >= 9pt
  3. 渲染后自动裁掉四周白边，避免无谓占页

用法：
    python tools/make_report_figures.py
依赖：Pillow、本机 Edge（用于无头渲染）
"""
import re
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FIG = os.path.join(ROOT, "docs", "figures")
EDGE = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"

FS_ATTR = re.compile(r'font-size="([\d.]+)"')
RECT = re.compile(r'<rect x="([\d.\-]+)" y="([\d.\-]+)" width="([\d.]+)" height="([\d.]+)"([^/>]*)/>')

# 图 -> (报告中的插入宽度 cm, 字号放大倍数)
# 数值根据每张图的宽高比与内容密度核定，改图后需重新核算
PLAN = {
    "architecture": (14.0, 1.45),
    "er":           (11.2, 1.36),
    "sequence":     (13.0, 1.45),
    "module":       (14.2, 2.45),
    "usecase":      (14.2, 2.10),
    "flow":         (3.20, 1.90),
    "state":        (6.30, 1.10),
}


def content_extent(svg):
    """算出 SVG 内所有图元的真实右下边界，用于修正 viewBox。"""
    mx = my = 0.0
    for m in re.finditer(r'<rect x="([\d.\-]+)" y="([\d.\-]+)" width="([\d.]+)" height="([\d.]+)"', svg):
        x, y, w, h = map(float, m.groups())
        mx, my = max(mx, x + w), max(my, y + h)
    for m in re.finditer(r'<text x="([\d.\-]+)" y="([\d.\-]+)"', svg):
        x, y = map(float, m.groups())
        mx, my = max(mx, x + 100), max(my, y + 16)
    for m in re.finditer(r'<ellipse cx="([\d.\-]+)" cy="([\d.\-]+)" rx="([\d.]+)" ry="([\d.]+)"', svg):
        cx, cy, rx, ry = map(float, m.groups())
        mx, my = max(mx, cx + rx), max(my, cy + ry)
    for m in re.finditer(r'<polygon points="([^"]+)"', svg):
        for px, py in re.findall(r'([\d.\-]+),([\d.\-]+)', m.group(1)):
            mx, my = max(mx, float(px)), max(my, float(py))
    for m in re.finditer(r'<path d="([^"]+)"', svg):
        for px, py in re.findall(r'([\d.\-]+)\s+([\d.\-]+)', m.group(1)):
            mx, my = max(mx, float(px)), max(my, float(py))
    return mx, my


def fix_viewbox(svg):
    m = re.search(r'viewBox="0 0 ([\d.]+) ([\d.]+)"', svg)
    if not m:
        return svg, 0, 0
    vw, vh = float(m.group(1)), float(m.group(2))
    mx, my = content_extent(svg)
    nw, nh = max(vw, mx + 16), max(vh, my + 16)
    if nw > vw + 1 or nh > vh + 1:
        svg = svg.replace(m.group(0), f'viewBox="0 0 {nw:.1f} {nh:.1f}"')
        svg = re.sub(r'width="[\d.]+"\s+height="[\d.]+"',
                     f'width="{nw:.1f}" height="{nh:.1f}"', svg, count=1)
    return svg, nw, nh


def grow(svg, f):
    """放大字号，并适度增高承载文字的矩形，避免文字溢出框外。"""
    svg = FS_ATTR.sub(lambda m: f'font-size="{float(m.group(1)) * f:.2f}"', svg)

    def rect(m):
        x, y, w, h, rest = m.groups()
        hf = float(h) * (f ** 0.55)
        ny = float(y) - (hf - float(h)) / 2
        return f'<rect x="{x}" y="{ny:.2f}" width="{w}" height="{hf:.2f}"{rest}/>'
    return RECT.sub(rect, svg)


def render(svg_path, png, w, h):
    url = "file:///" + svg_path.replace("\\", "/").replace(" ", "%20")
    subprocess.run([EDGE, "--headless=new", "--disable-gpu", "--hide-scrollbars",
                    f"--window-size={w},{h}", f"--screenshot={png}",
                    "--default-background-color=FFFFFFFF", "--virtual-time-budget=6000", url],
                   capture_output=True, timeout=180)
    return os.path.exists(png)


def main():
    from PIL import Image, ImageChops

    if not os.path.exists(EDGE):
        print("未找到 Edge，无法渲染。请修改脚本中的 EDGE 路径。")
        return 1

    for name, (W, f) in PLAN.items():
        src = os.path.join(FIG, name + ".svg")
        if not os.path.exists(src):
            print(f"  跳过 {name}：缺少 {src}")
            continue

        svg = open(src, encoding="utf-8").read()
        svg, nw, nh = fix_viewbox(svg)
        svg = grow(svg, f)

        tmp_svg = os.path.join(FIG, f"_{name}.svg")
        open(tmp_svg, "w", encoding="utf-8").write(svg)

        px_w = 2000
        px_h = int(px_w * nh / nw) + 300
        tmp_png = os.path.join(FIG, f"_{name}.png")
        if not render(tmp_svg, tmp_png, px_w, px_h):
            print(f"  渲染失败 {name}")
            continue

        im = Image.open(tmp_png).convert("RGB")
        bb = ImageChops.difference(im, Image.new("RGB", im.size, (255, 255, 255))).getbbox()
        if not bb:
            print(f"  空图 {name}")
            continue
        l, t, r, b = bb
        l, t = max(0, l - 12), max(0, t - 12)
        r, b = min(im.width, r + 12), min(im.height, b + 12)
        out = os.path.join(FIG, name + ".png")
        im.crop((l, t, r, b)).save(out)

        os.remove(tmp_svg)
        os.remove(tmp_png)
        print(f"  {name:14s} 插入 {W}cm  图高约 {W * (b - t) / (r - l):.1f}cm  -> {out}")

    print("\n完成。若修改了图的内容，请重新核算 PLAN 中的 (宽度, 放大倍数)。")
    return 0


if __name__ == "__main__":
    sys.exit(main())
