-- ============================================================
--  UIE 实验管理器 — MySQL 建库脚本
--
--  用途：
--    1) 课程设计交付物要求的「数据库导出脚本」
--    2) 把默认的 H2 文件库切换到真实 MySQL 时使用
--
--  使用方式：
--    mysql -u root -p < database/schema-mysql.sql
--    然后在 backend/src/main/resources/application-mysql.properties
--    里填好账号密码，启动时加 --spring.profiles.active=mysql
-- ============================================================

DROP DATABASE IF EXISTS uie_manager;
CREATE DATABASE uie_manager
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE uie_manager;

-- ------------------------------------------------------------
-- 用户：管理员 / 导师 / 学生，三位角色共用一张表
-- 每个业务实体用 owner_id 归属到用户，实现数据隔离
-- ------------------------------------------------------------
CREATE TABLE app_user (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    username      VARCHAR(60)  NOT NULL COMMENT '登录名，唯一',
    password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt 哈希，不存明文',
    display_name  VARCHAR(100)          DEFAULT '' COMMENT '显示名称',
    role          VARCHAR(20)  NOT NULL DEFAULT 'STUDENT'
                  COMMENT 'ADMIN / MENTOR / STUDENT',
    mentor_id     BIGINT                DEFAULT NULL COMMENT '学生所属导师的 user.id',
    email         VARCHAR(120)          DEFAULT '',
    enabled       BIT(1)       NOT NULL DEFAULT b'1' COMMENT '账号是否可用',
    created_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_username (username),
    KEY idx_user_role (role),
    KEY idx_user_mentor (mentor_id),
    CONSTRAINT fk_user_mentor FOREIGN KEY (mentor_id)
        REFERENCES app_user (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '用户账号';

-- ------------------------------------------------------------
-- 课题：一级容器
-- ------------------------------------------------------------
CREATE TABLE project (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    owner_id    BIGINT       NOT NULL COMMENT '所属用户（数据隔离键）',
    slug        VARCHAR(120) NOT NULL COMMENT '课题标识，同一用户下唯一',
    title       VARCHAR(200) NOT NULL DEFAULT '' COMMENT '显示标题',
    summary     VARCHAR(1000)         DEFAULT '' COMMENT '一句话说明',
    status      VARCHAR(40)  NOT NULL DEFAULT 'active'
                COMMENT 'active/running/done/failed/paused/planned/archived',
    order_no    INT                   DEFAULT 999 COMMENT '排序，越小越靠前',
    tags        VARCHAR(500)          DEFAULT '' COMMENT '逗号分隔',
    date        VARCHAR(60)           DEFAULT '',
    content     LONGTEXT              COMMENT '课题说明正文（Markdown，含 front matter）',
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_project_owner_slug (owner_id, slug),
    KEY idx_project_owner (owner_id),
    CONSTRAINT fk_project_owner FOREIGN KEY (owner_id)
        REFERENCES app_user (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '课题';

-- ------------------------------------------------------------
-- 版本：一次技术方向的调整
-- ------------------------------------------------------------
CREATE TABLE experiment_version (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    project_id  BIGINT       NOT NULL,
    slug        VARCHAR(120) NOT NULL,
    title       VARCHAR(200) NOT NULL DEFAULT '',
    summary     VARCHAR(1000)         DEFAULT '',
    status      VARCHAR(40)  NOT NULL DEFAULT 'active',
    order_no    INT                   DEFAULT 999,
    tags        VARCHAR(500)          DEFAULT '',
    date        VARCHAR(60)           DEFAULT '',
    content     LONGTEXT              COMMENT '版本说明正文（Markdown）',
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_version_slug (project_id, slug),
    KEY idx_version_project (project_id),
    CONSTRAINT fk_version_project FOREIGN KEY (project_id)
        REFERENCES project (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '版本';

-- ------------------------------------------------------------
-- 分支：同一版本下的并行探索路线
-- ------------------------------------------------------------
CREATE TABLE experiment_branch (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    version_id  BIGINT       NOT NULL,
    slug        VARCHAR(120) NOT NULL,
    title       VARCHAR(200) NOT NULL DEFAULT '',
    summary     VARCHAR(1000)         DEFAULT '',
    status      VARCHAR(40)  NOT NULL DEFAULT 'active',
    order_no    INT                   DEFAULT 999,
    tags        VARCHAR(500)          DEFAULT '',
    date        VARCHAR(60)           DEFAULT '',
    source      VARCHAR(120)          DEFAULT '' COMMENT '从哪条分支/哪一版演化来',
    dataset     VARCHAR(120)          DEFAULT '',
    seed        VARCHAR(60)           DEFAULT '',
    owner       VARCHAR(200)          DEFAULT '',
    metrics     VARCHAR(1000)         DEFAULT '' COMMENT '形如 PSNR:30.02;SSIM:0.936',
    content     LONGTEXT              COMMENT '分支正文（Markdown）',
    doc_path    VARCHAR(300)          DEFAULT '' COMMENT '逻辑路径，保持展示一致性',
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_branch_slug (version_id, slug),
    KEY idx_branch_version (version_id),
    CONSTRAINT fk_branch_version FOREIGN KEY (version_id)
        REFERENCES experiment_version (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '分支';

-- ------------------------------------------------------------
-- 中转站工单：一次「方案 → 报告 → 分析」的交接回合
-- 工单号在同一用户下唯一（不同用户可使用相同的课题 slug 与回合号）
-- ------------------------------------------------------------
CREATE TABLE handoff_ticket (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    owner_id     BIGINT       NOT NULL COMMENT '所属用户（数据隔离键）',
    ticket       VARCHAR(200) NOT NULL COMMENT '模型__分支短名__三位回合号',
    model        VARCHAR(120)          DEFAULT '',
    branch       VARCHAR(120)          DEFAULT '',
    branch_path  VARCHAR(300)          DEFAULT '',
    seq_no       INT                   DEFAULT 0,
    status       VARCHAR(40)  NOT NULL DEFAULT 'TO_DESKTOP'
                 COMMENT 'TO_DESKTOP/DESKTOP_DONE/TO_WEB/ARCHIVED',
    archived     BIT(1)       NOT NULL DEFAULT b'0',
    plan         LONGTEXT,
    report       LONGTEXT,
    review       LONGTEXT,
    plan_hash    VARCHAR(40)           DEFAULT '',
    review_hash  VARCHAR(40)           DEFAULT '',
    created_at   DATETIME(6)  NOT NULL,
    updated_at   DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ticket_owner (owner_id, ticket),
    KEY idx_ticket_model (owner_id, model, seq_no),
    CONSTRAINT fk_ticket_owner FOREIGN KEY (owner_id)
        REFERENCES app_user (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '中转站工单';

-- ------------------------------------------------------------
-- 交付说明
-- ------------------------------------------------------------
-- 本脚本只建结构。示例业务数据由应用首次启动时自动装载
-- （backend/src/main/resources/seed/experiments.json，含用户、课题、分支与工单）。
-- 若需要「带数据的完整备份」，请在应用跑过一次后执行：
--     mysqldump -u root -p uie_manager > database/dump-with-seed.sql
