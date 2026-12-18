# UIE 实验管理器（Java / Spring Boot 版）

软件体系结构课程设计项目。把原来零依赖的 Node 本地服务，重建为 **Spring Boot 3 + JPA** 的分层后端，
前端保留原有视觉与交互，改为调用 Java REST 接口。

> **本副本与原始项目的关系**
> 目录结构与交互逻辑沿用原项目；后端已整体用 Java 重写，数据从「Markdown 文件树」改为「数据库 + 正文存储」。
> 原有的真实实验内容已全部移除，现在库里是**随项目提供的示例数据**，用于演示功能，不是真实研究结果。

---

## 一、快速开始

### 方式 A：双击启动（推荐）

双击 **`启动.cmd`**，浏览器打开 <http://127.0.0.1:4318>。

- 有已构建的 jar 就直接跑
- 没有就自动调 Maven 构建一次
- 关闭命令行窗口即停止服务

### 方式 B：命令行

```bash
cd backend
mvn -DskipTests package
java -jar target/uie-manager.jar
```

要求：**JDK 17+**、Maven 3.8+。首次运行会在 `data/db/` 下自动建库并灌入示例数据（用户 + 课题 + 工单）。

打开页面后先登录。示例账号见第五节。

---

## 二、技术栈与分层

| 层次 | 实现 |
|---|---|
| 表现层 | 原生 HTML/CSS/JS 单页（`backend/src/main/resources/static/`） |
| 控制层 | Spring MVC `@RestController`，REST + JSON；`AuthFilter` 做登录态校验 |
| 服务层 | `AuthService` / `ExperimentService` / `DocumentService` / `HandoffService` / `AiService` / `SettingsService` / `SeedLoader` |
| 持久层 | Spring Data JPA + Hibernate，所有业务实体按 `owner_id` 归属到用户 |
| 数据库 | 默认 H2 文件库；可切 MySQL（`application-mysql.properties`） |

```
backend/src/main/java/com/uie/manager/
├── UieManagerApplication.java     启动类
├── entity/                        User / Project / ExperimentVersion / ExperimentBranch / HandoffTicket
├── repository/                   Spring Data JPA 仓库
├── service/                      业务逻辑
│   ├── AuthService                注册/登录/用户管理/统计；BCrypt 密码哈希
│   ├── AuthContext                当前请求的登录用户上下文
│   ├── ExperimentService          课题/版本/分支 CRUD，front matter 回填
│   ├── DocumentService            目录树装配、文档读写、全文搜索（按 ownerId 隔离）
│   ├── HandoffService             中转站工单与状态流转（按 ownerId 隔离）
│   ├── AiService                  DeepSeek 代理（含流式透传）
│   ├── SettingsService            AI 配置持久化、密钥脱敏
│   └── SeedLoader                 首次启动装载示例数据（用户/课题/工单）
├── support/                       FrontMatter 解析、哈希与字符串工具
└── web/                           控制器、登录过滤器、统一异常
```

---

## 三、多用户与权限

系统支持三类用户（注册页只开放学生与导师；超级管理员由示例数据提供或在管理端创建）：

| 角色 | 能力 |
|---|---|
| 学生 STUDENT | 注册时选择一位导师挂在其名下；拥有自己的实验数据空间（课题树/文档/中转站） |
| 导师 MENTOR | 拥有自己的实验数据空间；通过「我的学生」查看名下学生的课题统计，并可**只读**查看学生的完整实验数据与工单 |
| 超级管理员 ADMIN | 可管理用户身份、调整导师归属、新建和停用账号、恢复访问、删除用户、重置密码，并只读查看任意用户的实验数据 |

### 身份与访问权限

超级管理员在「用户管理」中可以打开 [全部用户](http://127.0.0.1:4318/#admin/all)、[学生](http://127.0.0.1:4318/#admin/students)、[导师](http://127.0.0.1:4318/#admin/mentors) 或 [超级管理员](http://127.0.0.1:4318/#admin/admins) 页面。各页支持按姓名、用户名、邮箱、导师搜索和按账号状态筛选。

- 在「身份权限」选择新身份并确认。每人同一时间使用一个身份，下一次请求即按新身份校验。原有课题、文档与工单仍属于原账号。
- 转为学生时须选择一位已启用的导师。学生也可保持身份并更换导师。导师转为其他身份前须指定另一位已启用的导师接收全部学生，包括已停用的学生。交接与身份变更同时生效。
- 在「更多」中停用账号可暂停全部访问，重新启用可恢复当前身份的权限。更改身份不会自动启用账号。管理员无法停用自己或更改自己的身份。

**数据隔离**：`project`、`handoff_ticket` 通过 `owner_id` 归属用户；`experiment_version` / `experiment_branch`
挂在课题之下。每个用户的 `/api/tree`、`/api/doc`、`/api/search`、`/api/handoff/*` 都只操作自己的数据；
不同用户可以使用相同的课题 slug（例如都叫 `coral-net`）而互不影响。

**只读查看**：`/api/tree?asUserId=`、`/api/doc?asUserId=`、`/api/search?asUserId=`、`/api/handoff/*?asUserId=`
由服务端校验：只有「管理员」或「该学生的导师」可以带 `asUserId` 读取；写接口永远只作用于当前登录用户。

**密码**：BCrypt 哈希存储，不保存明文；会话用 `HttpSession`（Cookie `JSESSIONID`，12 小时）。

---

## 四、接口一览

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/auth/register` | 公开注册（学生 / 导师） |
| POST | `/api/auth/login` | 登录，写入会话 |
| POST | `/api/auth/logout` | 退出 |
| GET | `/api/auth/me` | 当前登录用户（未登录返回 `user: null`） |
| GET | `/api/auth/mentors` | 注册页导师下拉列表（公开） |
| GET | `/api/tree` | 完整目录树（课题→版本→分支）；支持 `asUserId` |
| GET | `/api/search?q=` | 全文搜索，返回带上下文的片段；支持 `asUserId` |
| GET | `/api/doc?path=` | 读文档；支持 `asUserId` |
| POST | `/api/doc` | 写文档（自动回填 front matter 到列；新课题/版本/分支可自动创建） |
| DELETE | `/api/doc?path=` | 删分支文档 |
| GET/POST/PATCH/DELETE | `/api/projects...` | 课题/版本/分支结构化 CRUD |
| GET/POST | `/api/handoff/*` | 中转站：建档、收件、流转、导出、台账；GET 支持 `asUserId` |
| GET | `/api/mentor/students` | 导师查看名下学生（含统计） |
| GET/POST/DELETE | `/api/admin/users...` | 管理员：列出/新建/启停/重置密码/删除用户 |
| POST | `/api/admin/users/{id}/role` | 设置 `role`，转为学生时填写 `mentorId`，交接学生时填写 `transferMentorId`。可传 `currentRole` 检测身份冲突 |
| GET | `/api/admin/students` | 管理员：所有学生列表 |
| GET/POST | `/api/ai/config` | AI 配置（密钥只回传脱敏值） |
| POST | `/api/ai/chat` | 对话代理，`stream=true` 时透传 SSE |
| GET | `/api/ai/models` | 拉官方模型列表 |
| POST | `/api/asset` | 上传图片（按用户分目录存储） |
| GET | `/files/**` | 取回上传的图片 |

除 `/api/health`、`/api/auth/**` 外，其余 `/api/**` 都需要登录。

---

## 五、示例数据（写在数据库里，不在前端）

首次启动由 `SeedLoader` 从 `backend/src/main/resources/seed/experiments.json` 一次性写入数据库
（不是前端写死的数据）；库非空时会跳过装载。当前示例库含 **8 个用户 / 10 个课题 / 15 个版本 / 25 条分支 / 14 个工单**。

### 演示账号

| 角色 | 用户名 | 密码 | 姓名 | 导师 | 数据 |
|---|---|---|---|---|---|
| 超级管理员 | `admin` | `admin123` | 系统管理员 | — | 港池巡检、浮标视频（2 课题、3 版本、6 分支、7 工单） |
| 导师 | `zhangwei` | `123456` | 张伟 教授 | — | 课题 `uie-survey` |
| 导师 | `limin` | `123456` | 李敏 教授 | — | 课题 `temporal-uie` |
| 学生 | `wanghao` | `123456` | 王浩 | 张伟 教授 | `coral-net` / `shallow-restore` / `edge-deploy`（3 课题、5 版本、7 分支、3 工单） |
| 学生 | `chenjing` | `123456` | 陈静 | 张伟 教授 | `jellyfish-seg`（1 课题、2 版本、3 分支、1 工单） |
| 学生 | `liuyang` | `123456` | 刘洋 | 李敏 教授 | `seagrass-restore`（1 课题、2 版本、3 分支、1 归档工单） |
| 学生 | `zhaoxue` | `123456` | 赵雪 | 李敏 教授 | `lowlight-uie`（1 课题、1 版本、2 分支） |
| 学生（已停用） | `sunqi` | `123456` | 孙琦 | 李敏 教授 | 无课题；用于演示管理员停用/启用账号 |

### 演示路径建议

1. **学生 `wanghao` 登录**：看 3 个课题；打开 `coral-net → v1.0-color → scatter-aware` 看文档、
   公式渲染与下方回合链；搜索「散射」；分支对比；中转站里 `scatter-aware` 回合验身通过、
   `shallow-restore/gray-fix` 回合验身 **不通过（标红）**（演示方案与报告哈希不符的提醒机制）。
2. **导师 `zhangwei` 登录**：看自己的课题；点顶栏「我的学生」→ 看到王浩（3 课题/7 分支/3 工单）与陈静；
   点「查看实验进展」进入只读模式（顶部黄色提示条），可查看学生课题树、文档、搜索；点「返回我的实验」退出。
   导师看不到李敏名下的学生（接口返回 403）。
3. **管理员 `admin` 登录**：打开「港池巡检 · 铭牌辨读」→「1.0 · 反光抑制」→「局部高光保护」。
   在「回合」切换 001 与 002，对照阈值从 245 降至 230 时的方案、报告与分析，导出合并文档。
   与「全局增益基线」并排比较，再到「2.0 · 端侧验收」查看已交报告的量化分支和只有方案的夜间回放。
   「浮标视频 · 闪烁排查」的「运动门控」故意引用「固定增益」报告，用于演示方案哈希不符。
   点顶栏「用户管理」可查看全部 8 个账号及各自的数据规模，点「查看数据」可只读查看其他用户的实验。
4. **注册新账号**：在登录页「注册」页签，选择「学生」→ 选择导师（张伟/李敏）→ 注册后自动登录，数据为空，
   新建第一个课题后只会出现在自己的空间，不影响其他用户。

> 示例内容由项目提供，**数值为演示而编造**，不构成任何实验结论。

重置为初始示例：
```bash
python tools/reset_db.py     # 停服 + 删库，下次启动自动重灌
```

---

## 六、自检

```bash
python tools/smoke_test.py       # 39 项接口冒烟（以示例学生 wanghao 登录后执行）
python tools/multi_user_test.py  # 64 项多用户/权限/隔离断言（建议在刚重置的库上运行）
node tools/ui_test.js            # 11 项浏览器 UI 测试（需 Edge 以 9222 端口调试模式启动）
node tools/auth_ui_test.js       # 23 项登录/注册/导师看学生/管理员/只读界面测试
```

实测结果：**接口冒烟 39/39、多用户 64/64、原 UI 11/11、账号界面 23/23 通过**。

---

## 七、从 H2 切到 MySQL

1. 建库：`mysql -u root -p < database/schema-mysql.sql`（已包含 `app_user` 表与 `owner_id` 列）
2. 改 `backend/src/main/resources/application-mysql.properties` 里的账号密码
3. 启动加参数：`java -jar target/uie-manager.jar --spring.profiles.active=mysql`

---

## 八、已知限制

- 会话基于 `HttpSession`（单机内存会话），重启服务后需要重新登录；未做「记住我」与验证码
- 导师只能**只读**查看学生数据，不能代替学生修改；学生也不能查看导师或其他学生的数据
- 文档保存为整体覆盖，没有版本历史；并发编辑会互相覆盖
- AI 配置为全局（所有登录用户共享同一份 API Key 配置）
- 搜索是内存逐条匹配，数据量上万条后需要换成数据库全文索引

---

## 九、课程设计报告

项目报告及其全部素材在 `docs/` 下：

| 文件 | 说明 |
|---|---|
| `docs/UIE实验管理器-预习报告.docx` | 预习报告，14 页：需求分析 / 原型设计 / 数据库设计 |
| `docs/UIE实验管理器-课程设计报告.docx` | 课程设计报告，33 页：六章式，15 图 17 表 |
| 对应的 `.pdf` | 同版导出，便于预览打印 |
| `docs/UIE实验管理器-项目报告.docx` | 此前的项目考核报告（旧模板，保留备查） |
| `docs/报告与图表说明.md` | 三份报告的结构、格式参数、图表清单与数据说明 |
| `docs/figures/` | 设计图（`.drawio` + `.svg` + `.png`）、线框图与统计图表 |
| `docs/screenshots/` | 系统真实运行截图（含本次新增的登录/注册/我的学生/只读查看/用户管理截图） |
| `docs/test-results/` | 接口性能实测原始数据（JSON） |

> 注：三份报告写成于「多用户版」之前，报告内“不设多用户与权限体系”等表述已随本次功能新增而过时。
> 代码与使用说明以本 README 为准。

报告格式已按课程模板固定：A4、上下 2.54cm / 左右 3.17cm、正文宋体小四、
一级标题黑体三号加粗、图名在图下、表名在表上、按章编号、表格跨页重复表头。

重新生成图表素材（改图或改代码后执行）：

```bash
python tools/make_report_figures.py   # se_diagram 设计图 -> 高可读 PNG
python tools/make_wireframes.py       # 三张界面线框图
python tools/make_charts.py           # 性能 / 代码规模 / 测试分布统计图
python tools/bench_api.py             # 接口性能实测（需先启动服务并登录后可用）
```

> 设计图在 diagrams.net 里可直接编辑 `.drawio`；
> 重新导出后需重新核算字号放大倍数，否则图内文字插入 Word 后会偏小。
