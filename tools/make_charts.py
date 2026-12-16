# -*- coding: utf-8 -*-
"""生成报告统计图：API 响应时间（perf_api.png）、后端代码规模（code_size.png）、
测试断言分布（test_breakdown.png）。

用法：python tools/make_charts.py
依赖：matplotlib；数据来源：docs/test-results/api_benchmark.json 与 backend 源码
"""
import glob
import json
import os
from collections import defaultdict

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FIG = os.path.join(ROOT, "docs", "figures")
BENCH = os.path.join(ROOT, "docs", "test-results", "api_benchmark.json")
JAVA_DIR = os.path.join(ROOT, "backend", "src", "main", "java", "com", "uie", "manager")

plt.rcParams["font.sans-serif"] = ["Microsoft YaHei", "SimHei", "DejaVu Sans"]
plt.rcParams["axes.unicode_minus"] = False


def chart_perf():
    data = json.load(open(BENCH, encoding="utf-8"))
    ka = data["keep_alive"]
    labels = [k.replace("GET ", "").replace("?q=散射", "?q=…").replace("?path=...", "")
              for k in ka.keys()]
    med = [v["median"] for v in ka.values()]
    p95 = [v["p95"] for v in ka.values()]

    fig, ax = plt.subplots(figsize=(7.6, 3.4), dpi=200)
    y = list(range(len(med)))
    ax.barh(y, med, color="#4472C4", label="中位数")
    ax.barh(y, p95, left=med, color="#BDD7EE", label="中位数→P95 的增量")
    for i, (m, p) in enumerate(zip(med, p95)):
        ax.text(p + 0.4, i, f"{m:.1f} / {p:.1f} ms", va="center", fontsize=9)
    ax.set_yticks(y); ax.set_yticklabels(labels, fontsize=9)
    ax.invert_yaxis()
    ax.set_xlabel("响应时间 (ms)", fontsize=9)
    ax.set_xlim(0, max(p95) + 12)
    ax.set_title("API 响应时间实测（复用长连接，N=80 次/端点）", fontsize=11)
    ax.legend(fontsize=8, loc="lower right")
    ax.grid(axis="x", alpha=0.3, linestyle="--")
    ax.tick_params(axis="x", labelsize=8)
    for s in ("top", "right"):
        ax.spines[s].set_visible(False)
    plt.tight_layout()
    plt.savefig(os.path.join(FIG, "perf_api.png"), bbox_inches="tight", facecolor="white")
    plt.close()


def chart_code_size():
    d = defaultdict(int); files = defaultdict(int)
    for f in glob.glob(os.path.join(JAVA_DIR, "**", "*.java"), recursive=True):
        pkg = os.path.basename(os.path.dirname(f))
        if pkg == "manager":
            pkg = "app"
        d[pkg] += sum(1 for _ in open(f, encoding="utf-8"))
        files[pkg] += 1
    order = sorted(d.keys(), key=lambda k: d[k], reverse=True)
    pkgs = [(k, d[k], files[k]) for k in order]
    total_lines, total_files = sum(d.values()), sum(files.values())

    fig, ax = plt.subplots(figsize=(7.4, 2.9), dpi=200)
    names = [p[0] for p in pkgs][::-1]
    vals = [p[1] for p in pkgs][::-1]
    cnts = [p[2] for p in pkgs][::-1]
    b = ax.barh(names, vals, color="#4472C4")
    for rect, v, c in zip(b, vals, cnts):
        ax.text(rect.get_width() + 20, rect.get_y() + rect.get_height() / 2,
                f"{v} 行 / {c} 个类", va="center", fontsize=9)
    ax.set_title(f"后端 Java 代码规模分布（合计 {total_lines} 行 / {total_files} 个类）", fontsize=11)
    ax.set_xlabel("行数", fontsize=9)
    ax.set_xlim(0, max(vals) * 1.28)
    ax.grid(axis="x", alpha=0.3, linestyle="--")
    ax.tick_params(labelsize=9)
    for s in ("top", "right"):
        ax.spines[s].set_visible(False)
    plt.tight_layout()
    plt.savefig(os.path.join(FIG, "code_size.png"), bbox_inches="tight", facecolor="white")
    plt.close()


def chart_test():
    groups = [("单元测试", 8), ("集成测试", 9), ("接口冒烟", 39), ("界面测试", 11)]
    fig, ax = plt.subplots(figsize=(7.4, 2.4), dpi=200)
    gn = [g[0] for g in groups]; gv = [g[1] for g in groups]
    bars = ax.bar(gn, gv, color=["#4472C4", "#5B9BD5", "#70AD47", "#ED7D31"], width=0.55)
    for rect, v in zip(bars, gv):
        ax.text(rect.get_x() + rect.get_width() / 2, v + 0.8, str(v), ha="center", fontsize=10)
    ax.set_ylim(0, max(gv) + 8)
    ax.set_ylabel("断言数", fontsize=9)
    ax.set_title(f"测试断言分布（合计 {sum(gv)} 项，全部通过）", fontsize=11)
    ax.grid(axis="y", alpha=0.3, linestyle="--")
    for s in ("top", "right"):
        ax.spines[s].set_visible(False)
    plt.tight_layout()
    plt.savefig(os.path.join(FIG, "test_breakdown.png"), bbox_inches="tight", facecolor="white")
    plt.close()


if __name__ == "__main__":
    os.makedirs(FIG, exist_ok=True)
    chart_perf(); chart_code_size(); chart_test()
    print("charts written to", FIG)
