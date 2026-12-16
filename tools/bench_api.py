# -*- coding: utf-8 -*-
"""对运行中的服务做 API 响应时间实测，结果写入 docs/test-results/api_benchmark.json。

用法：
    1. 先启动服务（java -jar backend/target/uie-manager.jar）
    2. python tools/bench_api.py

方法：每个端点先预热 5 次；分别测量
  - keep_alive：复用单条 HTTP 长连接（http.client，N=80）
  - fresh_connection：每次新建 HTTP 连接（urllib，N=60）
记录 min / median / mean / p95 / max（单位 ms）。
"""
import http.client
import json
import os
import statistics
import time
import urllib.parse
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "docs", "test-results", "api_benchmark.json")
BASE_HOST, BASE_PORT = "127.0.0.1", 4318

ENDPOINTS = [
    ("GET /api/health", "/api/health"),
    ("GET /api/tree", "/api/tree"),
    ("GET /api/search?q=散射", "/api/search?q=" + urllib.parse.quote("散射")),
    ("GET /api/doc?path=...", "/api/doc?path=" + urllib.parse.quote(
        "projects/coral-net/v1.0-color/branches/scatter-aware.md")),
    ("GET /api/handoff/list", "/api/handoff/list"),
    ("GET /api/projects", "/api/projects"),
]


def stats(samples):
    s = sorted(samples)
    p95 = s[min(len(s) - 1, int(round(0.95 * (len(s) - 1))))]
    return {
        "n": len(s), "min": round(min(s), 2), "median": round(statistics.median(s), 2),
        "mean": round(statistics.mean(s), 2), "p95": round(p95, 2), "max": round(max(s), 2),
    }


def fresh_get(url):
    t0 = time.perf_counter()
    with urllib.request.urlopen(url, timeout=15) as r:
        r.read()
    return (time.perf_counter() - t0) * 1000.0


def main():
    base = f"http://{BASE_HOST}:{BASE_PORT}"
    # 预热连接
    for _, p in ENDPOINTS:
        fresh_get(base + p)

    fresh = {}
    for name, path in ENDPOINTS:
        for _ in range(5):
            fresh_get(base + path)
        fresh[name] = stats([fresh_get(base + path) for _ in range(60)])

    conn = http.client.HTTPConnection(BASE_HOST, BASE_PORT, timeout=15)
    keep = {}
    for name, path in ENDPOINTS:
        for _ in range(5):
            conn.request("GET", path); conn.getresponse().read()
        ts = []
        for _ in range(80):
            t0 = time.perf_counter()
            conn.request("GET", path)
            r = conn.getresponse(); r.read()
            ts.append((time.perf_counter() - t0) * 1000.0)
        keep[name] = stats(ts)
    conn.close()

    payload = {
        "base": base,
        "note": "本地回环 127.0.0.1 实测。fresh_connection 为每次新建 HTTP 连接（Python urllib，N=60）；"
                "keep_alive 为复用单条 HTTP 长连接（http.client，N=80）。"
                "数据为示例种子数据（3 课题 / 5 版本 / 7 分支），Java 17 + H2 文件库。",
        "fresh_connection": fresh,
        "keep_alive": keep,
    }
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    json.dump(payload, open(OUT, "w", encoding="utf-8"), ensure_ascii=False, indent=2)

    print(f"{'endpoint':28s} {'median(keep)':>12s} {'p95(keep)':>10s} {'median(fresh)':>14s}")
    for name, _ in ENDPOINTS:
        k, f = keep[name], fresh[name]
        print(f"{name:28s} {k['median']:10.2f}ms {k['p95']:8.2f}ms {f['median']:12.2f}ms")
    print("WROTE", OUT)


if __name__ == "__main__":
    main()
