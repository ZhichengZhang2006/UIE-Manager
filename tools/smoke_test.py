"""接口冒烟测试（多用户版：先以示例学生身份登录，再用会话 Cookie 调接口）。
用法：先启动服务，再运行  python tools/smoke_test.py
"""
import http.cookiejar
import json
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = "http://127.0.0.1:4318"
ok = 0
fail = []

cj = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))


def req(method, path, body=None):
    url = BASE + path
    data = None
    headers = {}
    if body is not None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        headers["Content-Type"] = "application/json"
    r = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with opener.open(r, timeout=20) as resp:
            raw = resp.read().decode("utf-8")
            return resp.status, (json.loads(raw) if raw.strip().startswith(("{", "[")) else raw)
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8")
        try:
            return e.code, json.loads(raw)
        except Exception:
            return e.code, raw[:200]


def check(name, cond, detail=""):
    global ok
    if cond:
        ok += 1
        print(f"  PASS  {name}")
    else:
        fail.append(name)
        print(f"  FAIL  {name}  {detail}")


# 0. 登录（后续所有 /api 请求都依赖会话）
s, d = req("POST", "/api/auth/login", {"username": "wanghao", "password": "123456"})
if s != 200:
    print("登录失败，无法继续冒烟测试：", s, d)
    raise SystemExit(2)
print("已登录：", d.get("user", {}).get("displayName"))

print("== 1. 基础 ==")
s, d = req("GET", "/api/health")
check("health", s == 200 and d.get("ok"), d)

s, tree = req("GET", "/api/tree")
check("tree 3 课题", s == 200 and len(tree["projects"]) == 3, len(tree.get("projects", [])))
p1 = tree["projects"][0]
check("课题有 2 版本", len(p1["versions"]) == 2, len(p1["versions"]))
check("v1.0 有 2 分支", len(p1["versions"][0]["branches"]) == 2, len(p1["versions"][0]["branches"]))
b = p1["versions"][0]["branches"][1]
check("分支带 metrics", b.get("metrics", {}).get("PSNR") == "29.06", b.get("metrics"))
check("分支带 path", b.get("path", "").endswith(".md"), b.get("path"))

print("== 2. 文档读写 ==")
s, doc = req("GET", "/api/doc?path=" + urllib.parse.quote(b["path"]))
check("读分支文档", s == 200 and "散射感知" in doc.get("content", ""), s)
orig = doc["content"]

s, r = req("POST", "/api/doc", {"path": b["path"], "content": orig + "\n\n## 冒烟测试追加\n"})
check("写分支文档", s == 200 and r.get("ok"), r)

s, doc2 = req("GET", "/api/doc?path=" + urllib.parse.quote(b["path"]))
check("写入生效", "冒烟测试追加" in doc2.get("content", ""), "")

s, r = req("POST", "/api/doc", {"path": b["path"], "content": orig})
check("还原文档", s == 200, r)

s, doc3 = req("GET", "/api/doc?path=" + urllib.parse.quote("projects/coral-net/project.md"))
check("读课题说明", s == 200 and "Coral-Net" in doc3.get("content", ""), s)

s, doc4 = req("GET", "/api/doc?path=" + urllib.parse.quote("projects/coral-net/v1.0-color/version.md"))
check("读版本说明", s == 200 and "色彩与对比度" in doc4.get("content", ""), s)

s, d = req("GET", "/api/doc?path=" + urllib.parse.quote("projects/nope/project.md"))
check("不存在返回 404", s == 404, s)

print("== 3. 搜索 ==")
s, r = req("GET", "/api/search?q=" + urllib.parse.quote("散射"))
check("搜索有结果", s == 200 and len(r.get("hits", [])) > 0, len(r.get("hits", [])))
s, r = req("GET", "/api/search?q=" + urllib.parse.quote("zzz不存在zzz"))
check("搜索无结果为空", s == 200 and len(r.get("hits", [])) == 0, r)

print("== 4. 结构化 CRUD ==")
s, r = req("POST", "/api/projects", {"slug": "smoke-test", "title": "冒烟课题", "summary": "临时"})
check("建课题", s == 200 and r.get("slug") == "smoke-test", r)

s, r = req("POST", "/api/projects", {"slug": "smoke-test", "title": "重复"})
check("重复课题 409", s == 409, s)

s, r = req("POST", "/api/projects/smoke-test/versions", {"slug": "v9", "title": "冒烟版本"})
check("建版本", s == 200, r)

s, r = req("POST", "/api/projects/smoke-test/versions/v9/branches",
           {"slug": "b9", "title": "冒烟分支", "metrics": {"X": "1"}})
check("建分支", s == 200 and r.get("slug") == "b9", r)

s, r = req("GET", "/api/projects/smoke-test/versions/v9/branches")
check("列分支", s == 200 and len(r) == 1, len(r) if isinstance(r, list) else r)

s, r = req("PATCH", "/api/projects/smoke-test/versions/v9/branches/b9", {"status": "done"})
check("改分支状态", s == 200 and r.get("status") == "done", r)

s, r = req("DELETE", "/api/projects/smoke-test")
check("删课题级联", s == 200 and r.get("ok"), r)

s, tree2 = req("GET", "/api/tree")
check("级联后只剩 3 课题", len(tree2["projects"]) == 3, len(tree2["projects"]))

print("== 5. 中转站 ==")
# 用带时间戳的临时分支名，保证重复运行也能得到回合号 1
branch = "smoke" + str(int(time.time()))[-5:]
s, r = req("GET", "/api/handoff/nextseq?model=coral-net&branch=" + branch)
check("下一回合号", s == 200 and r.get("seq") == 1, r)

plan = "---\ntitle: 测试方案\n---\n\n把散射模型改成按通道处理。\n"
s, r = req("POST", "/api/handoff/create",
           {"model": "coral-net", "branch": branch,
            "branchPath": b["path"], "plan": plan})
check("建档", s == 200 and r.get("ok"), r)
ticket = r.get("ticket")
check("工单号格式", ticket == "coral-net__" + branch + "__001", ticket)

s, r = req("POST", "/api/handoff/intake",
           {"ticket": ticket, "slot": "report",
            "text": "---\nplan_hash: " + "deadbeef1234" + "\n---\n\n报告正文\n"})
check("收报告", s == 200, r)

s, r = req("GET", "/api/handoff/get?ticket=" + ticket)
check("工单详情", s == 200 and r.get("slots", {}).get("report") is not None, s)
check("验身检出不符", r.get("verifyState") == "mismatch", r.get("verifyState"))

s, r = req("POST", "/api/handoff/move", {"ticket": ticket, "to": "TO_WEB"})
check("流转到 TO_WEB", s == 200 and r.get("status") == "TO_WEB", r)

s, r = req("POST", "/api/handoff/move", {"ticket": ticket, "to": "DESKTOP_DONE"})
check("非法流转被拒", s == 400, s)

s, r = req("GET", "/api/handoff/list")
all_tickets = [t["ticket"] for t in r.get("tickets", [])] + [t["ticket"] for t in r.get("archived", [])]
check("工单列表", s == 200 and ticket in all_tickets, all_tickets)

s, r = req("GET", "/api/handoff/export?ticket=" + ticket)
check("导出合并", s == 200 and "报告正文" in r.get("markdown", ""), s)

s, r = req("GET", "/api/handoff/ledger")
check("台账 3 行", s == 200 and len(r.get("rows", [])) == 3, r)

s, r = req("GET", "/api/handoff/branches")
check("分支下拉清单", s == 200 and len(r.get("branches", [])) == 7, len(r.get("branches", [])))

print("== 6. AI 配置 ==")
s, r = req("GET", "/api/ai/config")
check("AI 配置可读", s == 200 and "hasKey" in r, r)
check("密钥不泄露", "apiKey" not in r, list(r.keys()))

s, r = req("POST", "/api/ai/test", {})
check("无 key 测试返回 ok=false", s == 200 and r.get("ok") is False, r)

print("== 7. 前端 ==")
s, r = req("GET", "/")
check("首页可访问", s == 200 and "html" in str(r).lower(), s)

print()
print(f"通过 {ok}，失败 {len(fail)}")
if fail:
    print("失败项:", fail)
    raise SystemExit(1)
