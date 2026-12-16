# -*- coding: utf-8 -*-
"""绘制预习报告用的三张界面线框图（原型图）。"""
import os
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FIG = os.path.join(ROOT, "docs", "figures")
FONT = r"C:\Windows\Fonts\msyh.ttc"
FONTB = r"C:\Windows\Fonts\msyhbd.ttc"

W, H = 1600, 1000
BG = (255, 255, 255)
LINE = (60, 72, 88)
LIGHT = (244, 246, 250)
BLUE = (217, 226, 243)
BLUE2 = (210, 226, 252)
MUTED = (120, 130, 145)
DARK = (30, 38, 50)


def font(sz, bold=False):
    return ImageFont.truetype(FONTB if bold else FONT, sz)


def box(d, x0, y0, x1, y1, fill=None, outline=LINE, w=2, r=0, dash=None):
    if r:
        d.rounded_rectangle([x0, y0, x1, y1], radius=r, fill=fill, outline=outline, width=w)
    else:
        d.rectangle([x0, y0, x1, y1], fill=fill, outline=outline, width=w)


def txt(d, x, y, s, sz=18, bold=False, fill=DARK, anchor="la"):
    d.text((x, y), s, font=font(sz, bold), fill=fill, anchor=anchor)


def line(d, x0, y0, x1, y1, w=2, fill=LINE):
    d.line([x0, y0, x1, y1], fill=fill, width=w)


def topbar(d, active=None):
    box(d, 0, 0, W, 62, fill=(250, 251, 253), outline=LINE, w=2)
    txt(d, 26, 16, "UIE 实验管理器", 24, True)
    # 搜索框
    box(d, 260, 14, 780, 48, fill=BG, outline=MUTED, w=2, r=8)
    txt(d, 280, 22, "搜索实验内容、创新点、指标…  (Ctrl+K)", 16, False, MUTED)
    items = ["演进总览", "分支对比", "AI 助手", "主题"]
    x = 1040
    for it in items:
        if it == active:
            box(d, x - 10, 14, x + 110, 48, fill=BLUE, outline=LINE, w=1, r=8)
        txt(d, x, 22, it, 16, False)
        x += 140


# ============================================================
# 1. 主界面线框图
# ============================================================
def wire_home():
    im = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(im)
    topbar(d)

    # 三栏 + 文档区
    cols = [(0, 250, "① 课题", "＋"), (250, 540, "② 版本", "＋"), (540, 830, "③ 分支", "＋")]
    for x0, x1, title, plus in cols:
        box(d, x0, 62, x1, H, fill=(252, 253, 255), outline=LINE, w=2)
        txt(d, x0 + 14, 76, title, 20, True)
        box(d, x1 - 42, 74, x1 - 14, 102, fill=BG, outline=MUTED, w=1, r=6)
        txt(d, x1 - 28, 80, plus, 18, True, MUTED, "ma")

    # 课题卡片
    cards = [("Coral-Net 珊瑚礁增强", "进行中", "2 版本 · 4 分支\n面向浅海珊瑚礁拍摄的退化影像增强示例课题"),
             ("浅海浑浊水体复原", "进行中", "2 版本 · 2 分支\n专注于高浑浊场景的复原"),
             ("增强模型边缘部署", "暂停", "1 版本 · 1 分支\n展示「暂停」状态")]
    y = 115
    for i, (t, st, sub) in enumerate(cards):
        box(d, 10, y, 240, y + 132, fill=BLUE2 if i == 0 else BG, outline=LINE, w=2, r=10)
        txt(d, 22, y + 12, t, 15, True)
        box(d, 170, y + 10, 230, y + 38, fill=BG, outline=MUTED, w=1, r=6)
        txt(d, 200, y + 16, st, 13, False, MUTED, "ma")
        txt(d, 22, y + 46, sub.split("\n")[0], 13, False, MUTED)
        txt(d, 22, y + 82, sub.split("\n")[1][:14], 12, False, MUTED)
        y += 150

    # 版本卡片
    vers = [("v1.0-color", "1.0 · 色彩与对比度", "已完成", "2 条分支 · 2 已完成", True),
            ("v2.0-downstream", "2.0 · 下游分档增强", "进行中", "2 条分支", False)]
    y = 115
    for slug, t, st, sub, sel in vers:
        box(d, 260, y, 530, y + 150, fill=BLUE2 if sel else BG, outline=LINE, w=2, r=10)
        txt(d, 274, y + 12, slug, 13, False, MUTED)
        txt(d, 274, y + 34, t, 16, True)
        txt(d, 274, y + 108, sub, 13, False, MUTED)
        box(d, 430, y + 100, 520, y + 128, fill=BG, outline=MUTED, w=1, r=6)
        txt(d, 475, y + 106, st, 13, False, MUTED, "ma")
        y += 170

    # 分支卡片
    brs = [("A · 通道补偿基线", "已完成", "PSNR 24.31  SSIM 0.812  UIQM 2.71", False),
           ("B · 散射感知联合复原", "已完成", "PSNR 29.06  SSIM 0.883  UIQM 3.24", True)]
    y = 115
    for t, st, mt, sel in brs:
        box(d, 550, y, 820, y + 150, fill=BLUE2 if sel else BG, outline=LINE, w=2, r=10)
        txt(d, 564, y + 12, t, 16, True)
        box(d, 720, y + 10, 810, y + 38, fill=BG, outline=MUTED, w=1, r=6)
        txt(d, 765, y + 16, st, 13, False, MUTED, "ma")
        txt(d, 564, y + 52, "用简单的红通道增益补偿把偏青拉回来", 12, False, MUTED)
        txt(d, 564, y + 96, mt, 14, False)
        y += 170

    # 文档区
    box(d, 830, 62, W, H, fill=BG, outline=LINE, w=2)
    txt(d, 862, 78, "Coral-Net 珊瑚礁影像增强  /  1.0 · 色彩与对比度复原  /  B · 散射感知联合复原", 14, False, MUTED)
    box(d, 862, 112, 932, 140, fill=BLUE, outline=LINE, w=1, r=6)
    txt(d, 897, 118, "已完成", 13, False, DARK, "ma")
    box(d, 944, 112, 1064, 140, fill=BG, outline=MUTED, w=1, r=6)
    txt(d, 1004, 118, "来自 A · 通道补偿", 13, False, MUTED, "ma")
    txt(d, 862, 160, "B · 散射感知联合复原", 30, True)
    for yy, wl in [(226, 320), (256, 540), (286, 470), (336, 520), (366, 380)]:
        box(d, 862, yy, 862 + wl, yy + 14, fill=(232, 236, 242), outline=None, w=0)
    box(d, 862, 412, 1500, 470, fill=LIGHT, outline=LINE, w=1, r=8)
    txt(d, 880, 430, "I(x) = J(x) t(x) + A (1 − t(x))", 20, False)
    for i, s in enumerate(["•  J 是待恢复的清晰影像", "•  t 是透射率，随距离指数衰减", "•  A 是背景光"]):
        txt(d, 862, 492 + i * 30, s, 16, False)
    box(d, 862, 610, 1500, 700, fill=LIGHT, outline=LINE, w=1, r=8)
    txt(d, 880, 626, "2. 实现方式", 18, True)
    txt(d, 880, 658, "1. 用暗通道先验粗估 t，再按通道精修   2. 背景光 A 取最亮 0.1% 像素均值", 15, False, MUTED)
    # 底部回合条
    box(d, 862, 920, 1500, 976, fill=LIGHT, outline=LINE, w=1, r=8)
    txt(d, 880, 938, "回合  ① ——  方案 / 报告 / 分析    （分支文档下方挂载该分支的回合链）", 14, False, MUTED)

    im.save(os.path.join(FIG, "wire-home.png"))
    print("wire-home.png", im.size)


# ============================================================
# 2. 文档编辑界面线框图
# ============================================================
def wire_editor():
    im = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(im)
    topbar(d)

    # 面包屑 / 工具栏
    txt(d, 26, 78, "projects/coral-net/v1.0-color/branches/scatter-aware.md", 16, False, MUTED)
    btns = [("保存 (Ctrl+S)", True), ("取消", False), ("上传图片", False), ("插入模板", False)]
    x = 980
    for name, primary in btns:
        w = 150 if primary else 120
        box(d, x, 72, x + w, 110, fill=BLUE if primary else BG, outline=LINE, w=2, r=8)
        txt(d, x + w // 2, 80, name, 15, primary, DARK, "ma")
        x += w + 14
    box(d, 26, 128, W - 26, 136, fill=LINE, outline=None, w=0)

    # 左：编辑区
    box(d, 26, 150, 790, H - 30, fill=BG, outline=LINE, w=2)
    txt(d, 44, 160, "Markdown 源码", 18, True)
    lines = [
        "---",
        "title: B · 散射感知联合复原",
        "order: 2",
        "status: done",
        "from: A · 通道补偿基线",
        "dataset: CoralDemo-S",
        "metrics:",
        '  "PSNR": 29.06',
        '  "SSIM": 0.883',
        "tags: [散射, 物理模型]",
        "---",
        "",
        "# B · 散射感知联合复原",
        "",
        "## 1. 创新点",
        "从 A 的失败里得到的教训：颜色偏移和对比度损失",
        "是两个物理过程，不该用一个增益一起糊过去。",
        "",
        "$$ I(x) = J(x) t(x) + A (1 - t(x)) $$",
        "",
        "## 2. 实现方式",
        "1. 先用暗通道先验粗估 t，再按通道分别精修",
        "2. 背景光 A 取最亮 0.1% 像素的均值",
        "3. 反解 J 时对分母做下限保护",
    ]
    y = 196
    for ln in lines:
        col = (150, 110, 20) if ln.startswith("---") or ":" in ln[:14] else DARK
        txt(d, 44, y, ln, 14, False, col)
        y += 27

    # 右：预览区
    box(d, 810, 150, W - 26, H - 30, fill=(252, 253, 255), outline=LINE, w=2)
    txt(d, 828, 160, "实时预览", 18, True)
    txt(d, 828, 200, "B · 散射感知联合复原", 26, True)
    for yy, wl in [(252, 520), (280, 600), (308, 430)]:
        box(d, 828, yy, 828 + wl, yy + 14, fill=(232, 236, 242), outline=None, w=0)
    box(d, 828, 350, 1540, 404, fill=LIGHT, outline=LINE, w=1, r=8)
    txt(d, 846, 366, "I(x) = J(x) t(x) + A (1 − t(x))", 19, False)
    txt(d, 828, 426, "1. 先用暗通道先验粗估 t，再按通道分别精修", 16, False)
    txt(d, 828, 460, "2. 背景光 A 取最亮 0.1% 像素的均值", 16, False)
    txt(d, 828, 494, "3. 反解 J 时对分母做下限保护", 16, False)
    # 状态栏
    line(d, 810, 920, W - 26, 920, 1, MUTED)
    txt(d, 828, 936, "字数 1,284   行数 56   Ctrl+S 保存   未保存", 14, False, MUTED)

    im.save(os.path.join(FIG, "wire-editor.png"))
    print("wire-editor.png", im.size)


# ============================================================
# 3. 中转站界面线框图
# ============================================================
def wire_handoff():
    im = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(im)
    topbar(d, active="中转站")

    # 左：工单列表
    box(d, 0, 62, 420, H, fill=(252, 253, 255), outline=LINE, w=2)
    txt(d, 20, 78, "中转站 · 回合列表", 19, True)
    box(d, 320, 74, 400, 106, fill=BLUE, outline=LINE, w=1, r=8)
    txt(d, 360, 80, "＋ 新建回合", 13, False, DARK, "ma")

    tk = [("coral-net__scatter-aware__001", "待移交桌面端", True),
          ("coral-net__scatter-aware__002", "待回交网页端", False),
          ("shallow-restore__gray-fix__001", "已归档", False)]
    y = 130
    for t, st, sel in tk:
        box(d, 12, y, 408, y + 96, fill=BLUE2 if sel else BG, outline=LINE, w=2, r=10)
        txt(d, 26, y + 12, t, 14, True)
        txt(d, 26, y + 42, st, 13, False, MUTED)
        box(d, 300, y + 38, 396, y + 66, fill=BG, outline=MUTED, w=1, r=6)
        txt(d, 348, y + 44, "回合 001", 12, False, MUTED, "ma")
        y += 112

    # 右：工单详情
    box(d, 420, 62, W, H, fill=BG, outline=LINE, w=2)
    txt(d, 446, 84, "coral-net__scatter-aware__001", 24, True)
    box(d, 446, 130, 600, 162, fill=BLUE, outline=LINE, w=1, r=8)
    txt(d, 523, 137, "球在桌面端", 14, False, DARK, "ma")
    box(d, 616, 130, 800, 162, fill=BG, outline=MUTED, w=1, r=8)
    txt(d, 708, 137, "验身通过 497365f11a1e", 13, False, MUTED, "ma")

    # 三个槽位
    slots = [("方案  plan", "网页端 → 桌面端", "把散射模型按通道处理…"),
             ("报告  report", "桌面端 → 网页端", "plan_hash: 497365f11a1e\n…"),
             ("分析  review", "网页端 → 下一轮", "拖 .md 进来\n或点这里粘贴")]
    x = 446
    sw = 366
    for title, flow, body in slots:
        box(d, x, 200, x + sw, 640, fill=BG, outline=LINE, w=2, r=10)
        box(d, x, 200, x + sw, 252, fill=LIGHT, outline=LINE, w=1, r=10)
        txt(d, x + 14, 212, title, 17, True)
        txt(d, x + sw - 14, 216, flow, 12, False, MUTED, "ra")
        if "拖" in body:
            box(d, x + 16, 280, x + sw - 16, 560, fill=(250, 251, 253), outline=MUTED, w=1, r=8)
            txt(d, x + sw // 2, 400, body.replace("\n", "  "), 14, False, MUTED, "ma")
        else:
            yy = 280
            for ln in body.split("\n"):
                txt(d, x + 16, yy, ln, 14, False)
                yy += 30
            if title.startswith("方案"):
                box(d, x + 16, 330, x + sw - 16, 388, fill=LIGHT, outline=LINE, w=1, r=8)
                txt(d, x + 30, 346, "$$ I(x)=J(x)t(x)+A(1-t(x)) $$", 14, False)
                txt(d, x + 16, 430, "……", 16, False, MUTED)
        # 底部按钮
        box(d, x + 16, 590, x + 120, 624, fill=BG, outline=MUTED, w=1, r=8)
        txt(d, x + 68, 598, "复制全文", 13, False, MUTED, "ma")
        box(d, x + 134, 590, x + 238, 624, fill=BG, outline=MUTED, w=1, r=8)
        txt(d, x + 186, 598, "上传 .md", 13, False, MUTED, "ma")
        x += sw + 18

    # 底部操作
    box(d, 446, 690, 760, 740, fill=BLUE, outline=LINE, w=2, r=8)
    txt(d, 603, 704, "开始下一轮 →  TO_DESKTOP", 15, True, DARK, "ma")
    box(d, 780, 690, 930, 740, fill=BG, outline=LINE, w=2, r=8)
    txt(d, 855, 704, "归档 ARCHIVED", 14, False, DARK, "ma")
    box(d, 1000, 690, 1280, 740, fill=BG, outline=MUTED, w=1, r=8)
    txt(d, 1140, 704, "导出合并 .md", 14, False, MUTED, "ma")
    txt(d, 446, 790, "说明：状态只能由人工点击流转；系统不推断、不自动推进；", 15, False, MUTED)
    txt(d, 446, 824, "      报告声明的 plan_hash 与方案不一致时标红提示，但文件仍然保存。", 15, False, MUTED)

    im.save(os.path.join(FIG, "wire-handoff.png"))
    print("wire-handoff.png", im.size)


if __name__ == "__main__":
    os.makedirs(FIG, exist_ok=True)
    wire_home()
    wire_editor()
    wire_handoff()
