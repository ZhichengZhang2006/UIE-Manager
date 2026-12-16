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

要求：**JDK 17+**、Maven 3.8+。首次运行会在 `data/db/` 下自动建库并灌入示例数据。

---

## 二、技术栈与分层

| 层次 | 实现 |
|---|---|
| 表现层 | 原生 HTML/CSS/JS 单页（`backend/src/main/resources/static/`） |
| 控制层 | Spring MVC `@RestController`，REST + JSON |
| 服务层 | `ExperimentService` / `DocumentService` / `HandoffService` / `AiService` / `SettingsService` |
| 持久层 | Spring Data JPA + Hibernate |
| 数据库 | 默认 H2 文件库；可切 MySQL（`application-mysql.properties`） |

```
backend/src/main/java/com/uie/manager/
├── UieManagerApplication.java     启动类
├── entity/                        实体：Project / ExperimentVersion / ExperimentBranch / HandoffTicket
├── repository/                    Spring Data JPA 仓库
├── service/                       业务逻辑
│   ├── ExperimentService          课题/版本/分支 CRUD，front matter 回填
│   ├── DocumentService            目录树装配、文档读写、全文搜索
│   ├── HandoffService             中转站工单与状态流转
│   ├── AiService                  DeepSeek 代理（含流式透传）
│   ├── SettingsService            AI 配置持久化、密钥脱敏
│   └── SeedLoader                 首次启动装载示例数据
├── support/                       FrontMatter 解析、哈希与字符串工具
└── web/                           控制器、统一异常、静态资源配置
```

---

## 三、数据模型

```
课题 project
 └── 版本 experiment_version      ← 一次技术方向的调整
      └── 分支 experiment_branch  ← 同一版本下的并行探索路线
```

外加一张独立的中转站工单表 `handoff_ticket`。

正文（`.md` 内容）整体存进 `LONGTEXT`，同时把 front matter 里的
`title / status / summary / order / tags / metrics` 解析成独立列，
这样列表页不必逐条解析正文，排序和筛选都走数据库索引。

建表脚本：`database/schema-mysql.sql`。

---

## 四、接口一览

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/health` | 健康检查 |
| GET | `/api/tree` | 完整目录树（课题→版本→分支） |
| GET | `/api/search?q=` | 全文搜索，返回带上下文的片段 |
| GET | `/api/doc?path=` | 读文档 |
| POST | `/api/doc` | 写文档（自动回填 front matter 到列） |
| DELETE | `/api/doc?path=` | 删分支文档 |
| GET/POST/PATCH/DELETE | `/api/projects...` | 课题/版本/分支结构化 CRUD |
| GET/POST | `/api/handoff/*` | 中转站：建档、收件、流转、导出、台账 |
| GET/POST | `/api/ai/config` | AI 配置（密钥只回传脱敏值） |
| POST | `/api/ai/chat` | 对话代理，`stream=true` 时透传 SSE |
| GET | `/api/ai/models` | 拉官方模型列表 |
| POST | `/api/asset` | 上传图片 |

---

## 五、示例数据

首次启动自动装载（`backend/src/main/resources/seed/experiments.json`），含 3 个课题、5 个版本、7 条分支：

| 课题 | 用途 |
|---|---|
| Coral-Net 珊瑚礁影像增强 | 完整的三级结构，两条版本两条分支，展示对比与演化 |
| 浅海浑浊水体复原 | 结构更简单，展示课题之间颗粒度不同 |
| 增强模型边缘部署 | `paused` 状态，展示非活跃课题 |

内容由项目提供，**数值为演示而编造**，不构成任何实验结论。

重置为初始示例：
```bash
python tools/reset_db.py     # 停服 + 删库，下次启动自动重灌
```

---

## 六、自检

```bash
python tools/smoke_test.py   # 39 项接口测试（需服务已启动）
node tools/ui_test.js        # 11 项浏览器 UI 测试（需 Edge 以 9222 端口调试模式启动）
```

实测结果：**接口 39/39 通过，UI 11/11 通过**。

---

## 七、从 H2 切到 MySQL

1. 建库：`mysql -u root -p < database/schema-mysql.sql`
2. 改 `backend/src/main/resources/application-mysql.properties` 里的账号密码
3. 启动加参数：`java -jar target/uie-manager.jar --spring.profiles.active=mysql`

---

## 八、已知限制

- 无用户体系与权限控制：本地单用户工具，接口不鉴权
- 文档保存为整体覆盖，没有版本历史；并发编辑会互相覆盖
- AI 功能需要自备 API Key，未配置时相关按钮不可用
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
| `docs/screenshots/` | 系统真实运行截图 |
| `docs/test-results/` | 接口性能实测原始数据（JSON） |

报告格式已按课程模板固定：A4、上下 2.54cm / 左右 3.17cm、正文宋体小四、
一级标题黑体三号加粗、图名在图下、表名在表上、按章编号、表格跨页重复表头。

重新生成图表素材（改图或改代码后执行）：

```bash
python tools/make_report_figures.py   # se_diagram 设计图 -> 高可读 PNG
python tools/make_wireframes.py       # 三张界面线框图
python tools/make_charts.py           # 性能 / 代码规模 / 测试分布统计图
python tools/bench_api.py             # 接口性能实测（需先启动服务）
```

> 设计图在 diagrams.net 里可直接编辑 `.drawio`；
> 重新导出后需重新核算字号放大倍数，否则图内文字插入 Word 后会偏小。
