-- ============================================================
-- 标智审 BidGuard 数据库初始化脚本
-- MySQL 8.0+
-- 执行: mysql -uroot -p < schema.sql
-- ============================================================

CREATE DATABASE IF NOT EXISTS bidguard
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_0900_ai_ci;

USE bidguard;

-- ------------------------------------------------------------
-- 1. 用户
-- ------------------------------------------------------------
DROP TABLE IF EXISTS sys_user;
CREATE TABLE sys_user (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '用户ID',
    username    VARCHAR(50)  NOT NULL COMMENT '登录名',
    password    VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码',
    nickname    VARCHAR(50)  DEFAULT NULL COMMENT '昵称',
    email       VARCHAR(100) DEFAULT NULL COMMENT '邮箱',
    status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1-启用 0-禁用',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_username (username)
) ENGINE = InnoDB COMMENT = '用户';

-- ------------------------------------------------------------
-- 2. 角色
-- ------------------------------------------------------------
DROP TABLE IF EXISTS sys_role;
CREATE TABLE sys_role (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    role_code   VARCHAR(50) NOT NULL COMMENT '角色编码',
    role_name   VARCHAR(50) NOT NULL COMMENT '角色名称',
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_code (role_code)
) ENGINE = InnoDB COMMENT = '角色';

-- ------------------------------------------------------------
-- 3. 用户角色
-- ------------------------------------------------------------
DROP TABLE IF EXISTS sys_user_role;
CREATE TABLE sys_user_role (
    id      BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_role (user_id, role_id)
) ENGINE = InnoDB COMMENT = '用户角色';

-- ------------------------------------------------------------
-- 4. 投标项目
-- ------------------------------------------------------------
DROP TABLE IF EXISTS bid_project;
CREATE TABLE bid_project (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '项目ID',
    project_name  VARCHAR(200) NOT NULL COMMENT '项目名称',
    tenderer      VARCHAR(200) DEFAULT NULL COMMENT '招标人',
    bid_deadline  DATETIME     DEFAULT NULL COMMENT '投标截止时间',
    status        TINYINT      NOT NULL DEFAULT 0 COMMENT '0-进行中 1-已完成 2-已归档',
    description   VARCHAR(500) DEFAULT NULL COMMENT '项目描述',
    created_by    BIGINT       NOT NULL COMMENT '创建人',
    deleted       TINYINT      NOT NULL DEFAULT 0 COMMENT '0-正常 1-删除',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_created_by (created_by),
    KEY idx_status (status)
) ENGINE = InnoDB COMMENT = '投标项目';

-- ------------------------------------------------------------
-- 5. 标书文件
-- ------------------------------------------------------------
DROP TABLE IF EXISTS bid_document;
CREATE TABLE bid_document (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    project_id    BIGINT       NOT NULL COMMENT '项目ID',
    file_name     VARCHAR(255) NOT NULL COMMENT '文件名',
    file_path     VARCHAR(500) NOT NULL COMMENT 'MinIO 对象路径',
    file_hash     CHAR(64)     NOT NULL COMMENT 'SHA256',
    file_size     BIGINT       NOT NULL COMMENT '字节数',
    page_count    INT          DEFAULT NULL COMMENT '页数',
    version       INT          NOT NULL DEFAULT 1 COMMENT '版本号',
    parse_status  TINYINT      NOT NULL DEFAULT 0 COMMENT '0-待解析 1-解析中 2-成功 3-失败',
    deleted       TINYINT      NOT NULL DEFAULT 0,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_project_id (project_id),
    UNIQUE KEY uk_project_hash (project_id, file_hash)
) ENGINE = InnoDB COMMENT = '标书文件';

-- ------------------------------------------------------------
-- 6. 审查任务
-- ------------------------------------------------------------
DROP TABLE IF EXISTS review_task;
CREATE TABLE review_task (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    project_id     BIGINT        NOT NULL,
    document_id    BIGINT        NOT NULL,
    status         TINYINT       NOT NULL DEFAULT 0 COMMENT '0-待解析 1-解析中 2-审查中 3-完成 4-失败 5-已取消',
    progress       TINYINT       NOT NULL DEFAULT 0 COMMENT '0-100',
    issue_count    INT           NOT NULL DEFAULT 0 COMMENT '问题总数',
    fatal_count    INT           NOT NULL DEFAULT 0 COMMENT '致命问题数',
    error_message  VARCHAR(1000) DEFAULT NULL COMMENT '失败原因',
    started_at     DATETIME      DEFAULT NULL,
    finished_at    DATETIME      DEFAULT NULL,
    created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_project_id (project_id),
    KEY idx_status (status)
) ENGINE = InnoDB COMMENT = '审查任务';

-- ------------------------------------------------------------
-- 7. 问题清单
-- ------------------------------------------------------------
DROP TABLE IF EXISTS review_issue;
CREATE TABLE review_issue (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    task_id       BIGINT       NOT NULL,
    rule_code     VARCHAR(50)  NOT NULL COMMENT '规则编码',
    severity      TINYINT      NOT NULL COMMENT '1-致命 2-严重 3-一般',
    chapter       VARCHAR(200) DEFAULT NULL COMMENT '章节',
    page_no       INT          DEFAULT NULL COMMENT '页码',
    content       TEXT         COMMENT '问题描述',
    suggestion    TEXT         COMMENT '修改建议',
    legal_basis   VARCHAR(500) DEFAULT NULL COMMENT '法规依据',
    review_status TINYINT      NOT NULL DEFAULT 0 COMMENT '0-待复核 1-已确认 2-误报',
    review_remark VARCHAR(500) DEFAULT NULL COMMENT '复核意见',
    reviewed_by   BIGINT       DEFAULT NULL COMMENT '复核人ID',
    reviewed_at   DATETIME     DEFAULT NULL COMMENT '复核时间',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_task_id (task_id),
    KEY idx_severity (severity)
) ENGINE = InnoDB COMMENT = '问题清单';

-- ------------------------------------------------------------
-- 8. 规则配置
-- ------------------------------------------------------------
DROP TABLE IF EXISTS rule_config;
CREATE TABLE rule_config (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    rule_code    VARCHAR(50)  NOT NULL COMMENT '规则编码',
    rule_name    VARCHAR(100) NOT NULL COMMENT '规则名称',
    rule_type    TINYINT      NOT NULL COMMENT '1-页数 2-目录 3-业绩 4-混装 5-时间 6-签章',
    config_json  JSON         DEFAULT NULL COMMENT '规则参数',
    severity     TINYINT      NOT NULL DEFAULT 2 COMMENT '默认级别',
    enabled      TINYINT      NOT NULL DEFAULT 1 COMMENT '1-启用 0-停用',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rule_code (rule_code)
) ENGINE = InnoDB COMMENT = '规则配置';

-- ------------------------------------------------------------
-- 9. 知识库文档
-- ------------------------------------------------------------
DROP TABLE IF EXISTS knowledge_doc;
CREATE TABLE knowledge_doc (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    title        VARCHAR(255) NOT NULL,
    doc_type     TINYINT      NOT NULL COMMENT '1-法规 2-范本 3-规范',
    file_path    VARCHAR(500) DEFAULT NULL COMMENT 'MinIO 路径',
    content      LONGTEXT     COMMENT '纯文本内容',
    chunk_count  INT          NOT NULL DEFAULT 0 COMMENT '切片数',
    status       TINYINT      NOT NULL DEFAULT 0 COMMENT '0-待向量化 1-已向量化 2-失败',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_doc_type (doc_type)
) ENGINE = InnoDB COMMENT = '知识库文档';

-- ------------------------------------------------------------
-- 10. 对话会话
-- ------------------------------------------------------------
DROP TABLE IF EXISTS chat_session;
CREATE TABLE chat_session (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       NOT NULL,
    project_id  BIGINT       DEFAULT NULL COMMENT '关联项目',
    title       VARCHAR(200) DEFAULT NULL COMMENT '会话标题',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_user_id (user_id)
) ENGINE = InnoDB COMMENT = '对话会话';

-- ------------------------------------------------------------
-- 11. 对话消息
-- ------------------------------------------------------------
DROP TABLE IF EXISTS chat_message;
CREATE TABLE chat_message (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    session_id  BIGINT      NOT NULL,
    role        VARCHAR(20) NOT NULL COMMENT 'user / assistant',
    content     TEXT        NOT NULL,
    citations   JSON        DEFAULT NULL COMMENT '引用 [{page_no, chapter, snippet}]',
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_session_id (session_id)
) ENGINE = InnoDB COMMENT = '对话消息';

-- ------------------------------------------------------------
-- 12. 操作审计日志
-- ------------------------------------------------------------
DROP TABLE IF EXISTS audit_log;
CREATE TABLE audit_log (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       DEFAULT NULL COMMENT '操作人ID',
    username    VARCHAR(50)  DEFAULT NULL COMMENT '操作人',
    module      VARCHAR(50)  DEFAULT NULL COMMENT '模块',
    action      VARCHAR(100) DEFAULT NULL COMMENT '操作描述',
    method      VARCHAR(10)  DEFAULT NULL COMMENT 'HTTP 方法',
    uri         VARCHAR(500) DEFAULT NULL COMMENT '请求路径',
    params      TEXT         COMMENT '请求参数',
    ip          VARCHAR(64)  DEFAULT NULL,
    cost_ms     BIGINT       DEFAULT NULL COMMENT '耗时(毫秒)',
    success     TINYINT      NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
    error_msg   VARCHAR(1000) DEFAULT NULL COMMENT '异常信息',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_user_id (user_id),
    KEY idx_created_at (created_at)
) ENGINE = InnoDB COMMENT = '操作审计日志';

-- ------------------------------------------------------------
-- 13. 站内通知
-- ------------------------------------------------------------
DROP TABLE IF EXISTS notification;
CREATE TABLE notification (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    user_id     BIGINT        NOT NULL COMMENT '接收人',
    title       VARCHAR(200)  NOT NULL,
    content     VARCHAR(1000) DEFAULT NULL,
    type        TINYINT       NOT NULL DEFAULT 1 COMMENT '1-系统 2-审查完成 3-任务失败',
    biz_id      BIGINT        DEFAULT NULL COMMENT '关联业务ID',
    read_flag   TINYINT       NOT NULL DEFAULT 0 COMMENT '0-未读 1-已读',
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_user_read (user_id, read_flag)
) ENGINE = InnoDB COMMENT = '站内通知';

-- ------------------------------------------------------------
-- 14. 登录日志
-- ------------------------------------------------------------
DROP TABLE IF EXISTS login_log;
CREATE TABLE login_log (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       DEFAULT NULL,
    username    VARCHAR(50)  NOT NULL,
    ip          VARCHAR(64)  DEFAULT NULL,
    user_agent  VARCHAR(500) DEFAULT NULL,
    success     TINYINT      NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
    message     VARCHAR(200) DEFAULT NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_username (username),
    KEY idx_created_at (created_at)
) ENGINE = InnoDB COMMENT = '登录日志';

-- ============================================================
-- 初始化数据
-- ============================================================

-- 管理员 admin / admin123
INSERT INTO sys_user (username, password, nickname, email, status)
VALUES ('admin', '$2a$10$nIz0Q941/Mxhcd7Czo1vTeBySgjE8/eWq/S0jAfjVUCKyhhVhAMci', '管理员', 'admin@bidguard.local', 1);

-- 审查专家 reviewer / reviewer123
INSERT INTO sys_user (username, password, nickname, email, status)
VALUES ('reviewer', '$2b$10$P2rhdfkJWUoiFpQsaVVoue8PfVXcWAVwupm/d7zvGmRNWpE/1kBTq', '审查专家', 'reviewer@bidguard.local', 1);

INSERT INTO sys_role (role_code, role_name) VALUES ('ADMIN', '管理员'), ('USER', '普通用户'), ('REVIEWER', '审查专家');

INSERT INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id FROM sys_user u, sys_role r WHERE u.username = 'admin' AND r.role_code = 'ADMIN';

INSERT INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id FROM sys_user u, sys_role r WHERE u.username = 'reviewer' AND r.role_code = 'REVIEWER';

-- 废标红线规则（6 类）
INSERT INTO rule_config (rule_code, rule_name, rule_type, config_json, severity, enabled) VALUES
('PAGE_LIMIT',    '页数超限',       1, JSON_OBJECT('maxPages', 300, 'minPages', 100), 1, 1),
('TOC_ORDER',     '目录顺序错误',   2, JSON_OBJECT('requiredOrder', JSON_ARRAY('商务标', '技术标', '报价标')), 1, 1),
('PERF_QRCODE',   '业绩二维码缺失', 3, JSON_OBJECT('required', true), 1, 1),
('MIX_BIND',      '商务技术混装',   4, JSON_OBJECT('forbidden', true), 1, 1),
('PASSWORD_TIME', '密码时间不符',   5, JSON_OBJECT('maxDaysBeforeDeadline', 30), 2, 1),
('SIGNATURE',     '签字盖章缺失',   6, JSON_OBJECT('requiredChapters', JSON_ARRAY('投标函', '法定代表人授权书')), 2, 1);

-- 法规知识库（示例，实际导入全文）
INSERT INTO knowledge_doc (title, doc_type, content, status) VALUES
('中华人民共和国招标投标法', 1, '（节选）第二十七条 投标人应当按照招标文件的要求编制投标文件……', 0),
('中华人民共和国政府采购法', 1, '（节选）第三十五条 货物和服务项目实行招标方式采购的……', 0);
