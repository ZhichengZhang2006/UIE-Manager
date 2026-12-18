# -*- coding: utf-8 -*-
"""多用户 / 角色权限 / 数据隔离 / 示例数据 API 验证（64 项断言）。

需服务已启动，并建议在**刚重置过的示例库**上运行（脚本会创建临时用户与项目）。
用法：先 python tools/reset_db.py 并重启服务，再 python tools/multi_user_test.py
"""
import json, urllib.request, urllib.parse, http.cookiejar

BASE = "http://127.0.0.1:4318"
passed = 0
failed = 0

def check(name, cond, detail=""):
    global passed, failed
    if cond:
        passed += 1; print("PASS", name)
    else:
        failed += 1; print("FAIL", name, "|", detail)

def client():
    cj = http.cookiejar.CookieJar()
    op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))
    def req(method, path, body=None):
        data = json.dumps(body).encode() if body is not None else None
        r = urllib.request.Request(BASE + path, data=data, method=method,
                                   headers={"Content-Type": "application/json"} if data else {})
        try:
            with op.open(r) as resp:
                raw = resp.read().decode()
                try: return resp.status, json.loads(raw)
                except: return resp.status, raw
        except urllib.error.HTTPError as e:
            raw = e.read().decode()
            try: return e.code, json.loads(raw)
            except: return e.code, raw
    return req

# ---- 1. 未登录 ----
anon = client()
st, r = anon("GET", "/api/tree"); check("未登录访问 /api/tree 返回 401", st == 401, st)
st, r = anon("GET", "/api/health"); check("health 免登录", st == 200 and r.get("ok"), st)
st, r = anon("GET", "/api/auth/me"); check("/api/auth/me 未登录 user=null", st == 200 and r.get("user") is None, r)
st, r = anon("GET", "/api/auth/mentors"); check("导师列表公开可读且有 2 位导师",
    st == 200 and len(r.get("mentors", [])) == 2, r)

# ---- 2. 王浩（学生） ----
wang = client()
st, r = wang("POST", "/api/auth/login", {"username": "wanghao", "password": "123456"})
check("王浩登录成功", st == 200 and r["user"]["role"] == "STUDENT" and r["user"]["mentorName"].startswith("张伟"), r)
st, r = wang("GET", "/api/tree"); projs = [p["slug"] for p in r.get("projects", [])]
check("王浩的树有 3 个课题", st == 200 and projs == ["coral-net", "shallow-restore", "edge-deploy"], projs)
st, r = wang("GET", "/api/search?q=" + urllib.parse.quote("散射"))
check("王浩搜索命中", st == 200 and len(r.get("hits", [])) > 0, len(r.get("hits", [])))
st, r = wang("GET", "/api/handoff/list")
check("王浩有 3 个未归档工单", st == 200 and len(r.get("tickets", [])) == 3, len(r.get("tickets", [])))
gray = [t for t in r.get("tickets", []) if t["ticket"] == "shallow-restore__gray-fix__001"]
check("颜色一致性工单验身 mismatch 被标红提示", gray and gray[0]["verifyState"] == "mismatch", gray)
ok = [t for t in r.get("tickets", []) if t["ticket"] == "coral-net__scatter-aware__001"]
check("散射感知工单验身通过", ok and ok[0]["verifyState"] == "ok" and len(ok[0]["ticket"]) > 0, ok)
st, r = wang("GET", "/api/handoff/ledger"); check("台账 3 行", st == 200 and len(r.get("rows", [])) == 3, r)
st, r = wang("GET", "/api/doc?path=projects/coral-net/project.md")
check("王浩可读自己的课题文档", st == 200 and "Coral-Net" in r.get("content", ""), st)

# ---- 3. 陈静（学生，与王浩同导师） ----
chen = client()
st, r = chen("POST", "/api/auth/login", {"username": "chenjing", "password": "123456"})
check("陈静登录成功", st == 200, st)
st, r = chen("GET", "/api/tree")
check("陈静的树只有 1 个自己的课题", st == 200 and [p["slug"] for p in r["projects"]] == ["jellyfish-seg"], r.get("projects"))
st, r = chen("GET", "/api/doc?path=projects/coral-net/project.md")
check("陈静读不到王浩的课题（404）", st == 404, st)
st, r = chen("GET", "/api/search?q=" + urllib.parse.quote("散射"))
check("陈静搜索不到王浩的内容", st == 200 and len(r.get("hits", [])) == 0, len(r.get("hits", [])))
st, r = chen("GET", "/api/tree?asUserId=1")
check("陈静不能 asUserId 查看他人（403）", st == 403, st)

# ---- 4. 张伟（导师） ----
zhang = client()
st, r = zhang("POST", "/api/auth/login", {"username": "zhangwei", "password": "123456"})
check("张伟登录成功（导师）", st == 200 and r["user"]["role"] == "MENTOR", r)
st, r = zhang("GET", "/api/mentor/students")
studs = {s["username"]: s for s in r.get("students", [])}
check("张伟名下 2 位学生", st == 200 and set(studs) == {"wanghao", "chenjing"}, list(studs))
check("学生统计：王浩 3 课题 / 7 分支", studs.get("wanghao", {}).get("stats", {}).get("projects") == 3
      and studs.get("wanghao", {}).get("stats", {}).get("branches") == 7, studs.get("wanghao", {}).get("stats"))
check("学生统计：陈静 1 课题 / 3 分支", studs.get("chenjing", {}).get("stats", {}).get("projects") == 1
      and studs.get("chenjing", {}).get("stats", {}).get("branches") == 3, studs.get("chenjing", {}).get("stats"))
st, r = zhang("GET", "/api/tree")
check("张伟自己的树有 1 个自己的课题", st == 200 and [p["slug"] for p in r["projects"]] == ["uie-survey"], r.get("projects"))
wid = studs["wanghao"]["id"]
st, r = zhang("GET", f"/api/tree?asUserId={wid}")
check("张伟可只读查看王浩的树（3 课题）", st == 200 and len(r["projects"]) == 3, len(r.get("projects", [])))
st, r = zhang("GET", f"/api/doc?path=projects/coral-net/project.md&asUserId={wid}")
check("张伟可读王浩的课题文档", st == 200 and "Coral-Net" in r.get("content", ""), st)
st, r = zhang("GET", f"/api/handoff/list?asUserId={wid}")
check("张伟可看王浩的中转站列表", st == 200 and len(r.get("tickets", [])) == 3, len(r.get("tickets", [])))
st, r = zhang("GET", "/api/tree?asUserId=6")
check("张伟不能看李敏的学生（403）", st == 403, st)
st, r = zhang("GET", "/api/admin/users")
check("导师访问用户管理被拒（403）", st == 403, st)
# 导师试图只读查看学生，但写操作仍只作用于自己
st, r = zhang("POST", "/api/doc", {"path": "projects/coral-net/project.md", "content": "---\ntitle: 尝试改学生\n---\n"})
check("导师写入只会落在自己空间（不会改到王浩的 coral-net）", st == 200, st)
st, r = wang("GET", "/api/doc?path=projects/coral-net/project.md")
check("王浩的 coral-net 文档未被张伟影响", st == 200 and "Coral-Net" in r.get("content", ""), r.get("content", "")[:40])

# ---- 5. 李敏（导师） ----
li = client()
st, r = li("POST", "/api/auth/login", {"username": "limin", "password": "123456"})
st, r = li("GET", "/api/mentor/students")
check("李敏名下 3 位学生（含停用的孙琦）", st == 200 and {s["username"] for s in r["students"]} == {"liuyang", "zhaoxue", "sunqi"}, [s["username"] for s in r["students"]])
st, r = li("GET", "/api/tree")
check("李敏自己的树有 1 个课题 temporal-uie", st == 200 and [p["slug"] for p in r["projects"]] == ["temporal-uie"], r.get("projects"))
st, r = li("GET", f"/api/tree?asUserId={wid}")
check("李敏不能看张伟的学生王浩（403）", st == 403, st)

# ---- 6. 停用账号登录 ----
sun = client()
st, r = sun("POST", "/api/auth/login", {"username": "sunqi", "password": "123456"})
check("停用账号登录被拒（403）", st == 403 and "停用" in r.get("message", ""), (st, r))

# ---- 7. 管理员 ----
adm = client()
st, r = adm("POST", "/api/auth/login", {"username": "admin", "password": "admin123"})
check("管理员登录成功", st == 200 and r["user"]["role"] == "ADMIN", r)
st, r = adm("GET", "/api/admin/users")
users = {u["username"]: u for u in r}
check("管理员看到全部 8 个用户", st == 200 and len(users) == 8
      and {"admin", "zhangwei", "limin", "wanghao", "chenjing", "liuyang", "zhaoxue", "sunqi"} == set(users), list(users))
check("管理员视图带统计（王浩 3 课题）", users["wanghao"]["stats"]["projects"] == 3, users["wanghao"]["stats"])
# 管理员自己的实验空间和工单，不使用 asUserId。
stats = users["admin"]["stats"]
check("管理员示例规模", [stats[k] for k in ("projects", "versions", "branches", "tickets")] == [2, 3, 6, 7], stats)
st, tree = adm("GET", "/api/tree")
paths = {b["path"] for p in tree["projects"] for v in p["versions"] for b in v["branches"]}
st, rounds = adm("GET", "/api/handoff/list")
all_rounds = rounds["tickets"] + rounds["archived"]
check("管理员工单覆盖全部分支", len(paths) == 6 and paths == {t["branchPath"] for t in all_rounds})
check("四种流转状态及归档标识一致",
      {t["status"] for t in all_rounds} == {"TO_DESKTOP", "DESKTOP_DONE", "TO_WEB", "ARCHIVED"}
      and all(t["archived"] == (t["status"] == "ARCHIVED") for t in all_rounds))
st, chain = adm("GET", "/api/handoff/by-branch?model=harbor-sign&branch=glare-mask")
check("高光保护两个回合都包含方案、报告与分析",
      [t["seq"] for t in chain["tickets"]] == [1, 2] and all(
          t["verifyState"] == "ok" and all(t["has"].values()) for t in chain["tickets"]))
check("仅错投演练验身失败",
      [t["branch"] for t in all_rounds if t["verifyState"] == "mismatch"] == ["motion-gate"])
st, export = adm("GET", "/api/handoff/export?ticket=harbor-sign__glare-mask__002")
check("管理员第二轮可导出完整记录", st == 200 and all(
      x in export["markdown"] for x in ("## 方案", "## 报告", "## 分析与下一步", "182/200")))
st, r = wang("GET", "/api/doc?path=projects/harbor-sign/project.md")
check("学生无法读取管理员的示例课题", st == 404, st)
st, r = adm("GET", f"/api/tree?asUserId={wid}")
check("管理员可查看任意用户的数据", st == 200 and len(r["projects"]) == 3, len(r.get("projects", [])))
# 新建用户
st, r = adm("POST", "/api/admin/users", {"username": "teststu", "password": "123456", "displayName": "测试学生", "role": "STUDENT", "mentorId": users["zhangwei"]["id"]})
check("管理员新建学生成功", st == 200 and r["username"] == "teststu" and r["mentorName"].startswith("张伟"), r)
tid = r.get("id")
# 停用 / 启用
st, r = adm("POST", f"/api/admin/users/{tid}/enabled", {"enabled": False})
check("管理员停用新用户", st == 200 and r["enabled"] is False, r)
st, r = adm("POST", f"/api/admin/users/{tid}/enabled", {"enabled": True})
check("管理员启用新用户", st == 200 and r["enabled"] is True, r)
# 重置密码
st, r = adm("POST", f"/api/admin/users/{tid}/password", {"password": "654321"})
check("管理员重置密码", st == 200 and r.get("ok"), r)
t = client()
st, r = t("POST", "/api/auth/login", {"username": "teststu", "password": "654321"})
check("新用户用新密码登录成功", st == 200, st)
# 删除新用户
st, r = adm("DELETE", f"/api/admin/users/{tid}")
check("管理员删除用户", st == 200 and r.get("ok"), r)
st, r = adm("POST", f"/api/admin/users/{users['admin']['id']}/enabled", {"enabled": False})
check("管理员不能停用自己", st == 400, st)
st, r = adm("DELETE", f"/api/admin/users/{users['limin']['id']}")
check("有学生的导师不能被删除", st == 400 and "学生" in r.get("message", ""), r)

# ---- 8. 注册（公开） ----
reg = client()
st, r = reg("POST", "/api/auth/register", {"username": "newstu", "password": "123456", "displayName": "新同学", "role": "STUDENT", "mentorId": users["limin"]["id"], "email": "new@uie.local"})
check("学生注册（在导师名下）成功并自动登录", st == 200 and r["user"]["role"] == "STUDENT" and r["user"]["mentorName"].startswith("李敏"), r)
st, r = reg("GET", "/api/tree")
check("新学生初始数据为空", st == 200 and r.get("projects") == [], r.get("projects"))
st, r = reg("POST", "/api/auth/register", {"username": "newstu", "password": "123456", "role": "MENTOR"})
check("重复用户名注册被拒（409）", st == 409, st)
st, r = reg("POST", "/api/auth/register", {"username": "badstu", "password": "123456", "role": "STUDENT"})
check("学生不选导师注册被拒（400）", st == 400, st)
st, r = reg("POST", "/api/auth/register", {"username": "fakeadmin", "password": "123456", "role": "ADMIN"})
check("公开注册不能注册管理员（400）", st == 400, st)
st, r = reg("POST", "/api/auth/register", {"username": "newmentor", "password": "123456", "displayName": "新导师", "role": "MENTOR"})
check("导师注册成功", st == 200 and r["user"]["role"] == "MENTOR", r)

# ---- 9. 新学生新建课题 → 自己的空间 ----
st, r = reg("POST", "/api/doc", {"path": "projects/my-first/project.md", "content": "---\ntitle: 我的第一个课题\norder: 1\nstatus: active\nsummary: 新建测试\n---\n\n# 我的第一个课题\n"})
check("新学生写文档自动创建课题", st == 200 and r.get("ok"), r)
st, r = reg("GET", "/api/tree")
check("新学生能看到自己新建的课题", st == 200 and [p["slug"] for p in r["projects"]] == ["my-first"], r.get("projects"))
# 原有用户的树不受影响
st, r = wang("GET", "/api/tree")
check("王浩的树仍为 3 课题", st == 200 and len(r["projects"]) == 3, len(r.get("projects", [])))
# 同名课题：学生自己与王浩都可用 coral-net，互不影响
st, r = reg("POST", "/api/doc", {"path": "projects/coral-net/project.md", "content": "---\ntitle: 另一个 coral-net\n---\n\n# 私有的 coral-net\n"})
check("不同用户可创建同名课题（隔离）", st == 200, st)
st, r = wang("GET", "/api/doc?path=projects/coral-net/project.md")
check("王浩的 coral-net 不受影响", st == 200 and "Coral-Net" in r.get("content", ""), r.get("content", "")[:30])

# ---- 10. 退出 ----
st, r = reg("POST", "/api/auth/logout", {})
st, r = reg("GET", "/api/tree")
check("退出后访问 /api/tree 返回 401", st == 401, st)

print(f"\nTOTAL pass={passed} fail={failed}")
