# BidInsight 标勘智审

> 投标文件智能审查平台 — 上传标书，自动解析、跑废标红线、检索法规、生成问题清单和修改建议。

## 技术栈

| 层 | 技术 | 版本 |
|---|---|---|
| Java | Java | 21 |
| 业务框架 | Spring Boot | 3.5 |
| ORM | MyBatis-Plus | 3.5.x |
| 鉴权 | Spring Security + JWT | |
| Python | Python | 3.12 |
| AI（Python） | FastAPI + LangGraph | 0.115 / 1.x |
| 检索 | 内存混合检索（Dense 向量 + BM25） | |
| 数据库 | MySQL 8 | |
| 缓存 | Redis 7 | |
| 对象存储 | MinIO | |
| 消息队列 | RabbitMQ | |
| 文档解析 | PyMuPDF / python-docx / PaddleOCR | |
| 前端 | Vue 3 + Vue Router + Vite + TypeScript（手写 CSS） | 3.5 / 4.5 / 6.x / 5.7 |

## 架构

```mermaid
flowchart LR
    Client[客户端 / Swagger]

    subgraph Java["Java 主服务 :8080（唯一写库方）"]
        Auth[bidguard-auth<br/>登录 / JWT / 权限]
        Biz[bidguard-business<br/>项目 / 文档 / 审查 / 对话]
        AI[bidguard-ai<br/>PythonAiClient / HmacSigner]
        Common[bidguard-common<br/>Result / BizException]
    end

    subgraph Py["Python AI 模块 :8000（无状态）"]
        API[FastAPI 路由]
        P[parse_agent]
        R[review_agent<br/>6 条硬规则]
        C[chat_agent<br/>RAG 混合检索]
        Rep[report_agent]
    end

    Worker[审查 Worker<br/>RabbitMQ 消费者]
    MySQL[(MySQL 8)]
    Redis[(Redis 7)]
    MinIO[(MinIO)]
    MQ[[RabbitMQ]]

    Client --> Auth
    Client --> Biz
    Biz --> AI
    AI -- "HMAC 内部调用" --> API
    Biz -- "审查消息（含规则配置）" --> MQ
    MQ --> Worker
    Worker --> P
    Worker --> R
    Worker -- "HMAC 回调（状态/问题）" --> Biz
    API --> C
    API --> Rep
    Biz --> MySQL
    Biz --> Redis
    Biz --> MinIO
```

核心链路时序：

```mermaid
sequenceDiagram
    participant U as 客户端
    participant J as Java 服务
    participant MQ as RabbitMQ
    participant W as Python Worker
    participant DB as MySQL
    participant M as MinIO

    U->>J: 分片上传（init / upload / complete）
    J->>M: 合并分片
    J->>DB: 保存文档
    U->>J: POST /api/projects/{id}/review
    J->>DB: 创建任务（status=0）
    J->>MQ: 发送审查消息（规则来自 rule_config）
    U->>J: 订阅 SSE /stream
    MQ->>W: 消费消息
    W->>M: 下载标书
    W->>J: 回调 parsing / parsed
    J-->>U: SSE progress
    W->>W: 6 条硬规则 + 语义审查
    W->>J: 回调 done + issues
    J->>DB: 落库问题清单
    J-->>U: SSE done
    U->>J: GET /report 下载 Word
    J->>W: /v1/report（HMAC）
    W-->>J: docx 字节流
```

## 模块拆分

### Java（Maven 多模块，4 个）

| 模块 | 职责 | 对外提供 | 禁止 |
|---|---|---|---|
| bidguard-common | 共享内核 | `Result<T>` / `PageResp<T>` / `BizException` | 不依赖 Web / DB / 业务模块 |
| bidguard-auth | 认证授权 | 登录 / JWT / `CurrentUser` / Security 链 / 用户 | 不碰业务 |
| bidguard-ai | Java↔Python 边界 | `PythonAiClient` / `HmacSigner` / 内部回调 | 不写库、不做状态流转 |
| bidguard-business | 业务与装配 | 项目 / 文档 / 审查 / SSE / 全局异常 / 启动类 | 不直接调 Python（走 ai 模块） |

依赖只能向下：`business → auth/ai → common`；跨模块只调 Service/Client 接口，不碰对方 Mapper/Entity。

### Python（LangGraph Agent，4 个）

| Agent | 职责 |
|---|---|
| parse_agent | 文档 → 章节树 + 页码（扫描件 OCR 兜底） |
| review_agent | 6 条硬规则 + LLM 语义审查 |
| chat_agent | RAG 混合检索 + 引用问答 |
| report_agent | 问题清单 → Word 报告 |

## 目录结构

```
bidguard/
├── docker-compose.yml
├── README.md
├── sql/
│   └── schema.sql                      # 建表 + 初始化数据
├── java-service/                       # Maven 多模块（4 个）
│   ├── pom.xml                         # parent
│   ├── bidguard-common/                # 通用
│   │   └── src/main/java/com/bidguard/common/
│   │       ├── Result.java
│   │       ├── PageResp.java
│   │       ├── ErrorCode.java
│   │       └── BizException.java
│   ├── bidguard-auth/                  # 认证
│   │   └── src/main/java/com/bidguard/
│   │       ├── auth/                   # 登录 / JWT / 过滤器 / SecurityConfig
│   │       └── user/                   # 用户实体与 Mapper
│   ├── bidguard-ai/                    # Java↔Python 边界
│   │   └── src/main/java/com/bidguard/ai/
│   │       ├── PythonAiClient.java     # WebClient 调 Python（统一 HMAC 签名）
│   │       ├── HmacSigner.java         # HMAC-SHA256 签名 / 校验
│   │       ├── AiProperties.java
│   │       └── AiConfig.java
│   └── bidguard-business/              # 业务 + 启动模块
│       └── src/main/
│           ├── java/com/bidguard/
│           │   ├── BidGuardApplication.java
│           │   ├── project/            # 项目 CRUD
│           │   ├── document/           # 分片上传
│           │   ├── review/             # 审查任务 + 状态机 + 报告
│           │   ├── chat/               # 会话 / 消息 / SSE 对话
│           │   └── web/                # 内部回调入口（HMAC 校验）
│           └── resources/application.yml
├── python-ai/                          # FastAPI + LangGraph
│   ├── pyproject.toml
│   ├── .env.example
│   ├── app/
│   │   ├── main.py
│   │   ├── core/                       # 配置 / HMAC / 解析结果存储
│   │   ├── api/                        # parse / review / retrieve / chat / report
│   │   ├── agents/                     # 4 个 LangGraph Agent
│   │   │   ├── parse_agent.py
│   │   │   ├── review_agent.py
│   │   │   ├── chat_agent.py
│   │   │   ├── report_agent.py
│   │   │   └── tools.py
│   │   ├── parser/                     # PyMuPDF / docx / OCR
│   │   ├── rules/                      # 6 条规则
│   │   ├── rag/                        # 切分 / embedding / 混合检索 / 重排
│   │   └── worker.py                   # RabbitMQ 消费者
│   └── tests/
├── frontend/                           # Vue 3 + Vite + TypeScript 前端
│   ├── package.json
│   ├── vite.config.ts                  # /api 代理到 localhost:8080
│   └── src/
│       ├── main.ts / App.vue / router.ts / auth.ts
│       ├── api/                        # http 封装 / SSE 解析 / 类型
│       ├── components/                 # AppShell / Seal / UiDialog / UiPagination ...
│       ├── views/                      # 登录 / 工作台 / 项目 / 审查任务 / 问答 / 通知
│       │   └── admin/                  # 规则 / 知识库 / 用户 / 操作日志 / 登录与在线
│       ├── styles/main.css             # 校样案卷设计变量与基础样式
│       └── utils/format.ts
└── docs/
    ├── design.md                       # 设计文档
    ├── api.md                          # 接口契约
    ├── demo.md                         # 演示指南
    └── interview.md                    # 项目讲解稿（面试用）
```

## 快速开始

### 1. 初始化数据库

```bash
mysql -uroot -p < sql/schema.sql
```

默认账号：`admin / admin123`（管理员）、`reviewer / reviewer123`（审查专家，可复核问题）

### 2. 启动基础设施

```bash
docker compose up -d mysql redis minio rabbitmq
```

### 3. 启动 Python AI 模块

```bash
cd python-ai
pip install -r requirements.txt
uvicorn app.main:app --port 8000 --reload --workers 1
```

> 解析结果保存在进程内存（`app/core/store.py`），必须单 worker 运行；多 worker 会因请求落到不同进程而 404。

另开终端启动审查 Worker（消费 RabbitMQ，回调 Java）：

```bash
cd python-ai
python -m app.worker
```

Swagger: http://localhost:8000/docs

### 4. 启动 Java 主服务

```bash
cd java-service
mvn spring-boot:run -pl bidguard-business -am
```

若 `spring-boot:run` 在父模块报找不到启动类，可先打包再直接运行 jar：

```bash
cd java-service
mvn -q -DskipTests package
java -jar bidguard-business/target/bidguard-business-1.0.0.jar
```

Swagger: http://localhost:8080/swagger-ui.html

### 5. 启动前端

```bash
cd frontend
npm install
npm run dev        # http://localhost:5173 ，/api 已代理到 8080
```

生产构建：`npm run build`（先执行 `vue-tsc --noEmit` 类型检查，产物在 `frontend/dist`）。

### 6. 一键演示

```bash
python scripts/gen_sample.py   # 生成样例标书 PDF
bash scripts/demo.sh           # 登录 → 建项目 → 上传 → 审查 → 问题清单
```

完整说明见 [docs/demo.md](docs/demo.md)。

## 接口一览

### Java 主服务

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/auth/login` | 登录拿 JWT（限流 5 次/分钟） |
| GET | `/api/auth/me` | 当前登录用户 |
| PUT | `/api/auth/password` | 修改本人密码 |
| POST | `/api/auth/logout` | 登出（JWT 黑名单） |
| POST | `/api/projects` | 创建项目（支持幂等键） |
| GET | `/api/projects` | 项目列表 |
| GET | `/api/projects/{id}` | 项目详情 |
| PUT | `/api/projects/{id}` | 更新项目 |
| PUT | `/api/projects/{id}/status` | 修改项目状态 |
| DELETE | `/api/projects/{id}` | 删除项目（逻辑删除） |
| GET | `/api/projects/{id}/stats` | 项目统计（任务/问题/严重度/规则分布） |
| POST | `/api/projects/{id}/documents` | 分片上传（init/upload/complete） |
| GET | `/api/projects/{id}/documents` | 文档列表 |
| DELETE | `/api/projects/{id}/documents/{documentId}` | 删除文档（逻辑删除 + 清理对象） |
| POST | `/api/projects/{id}/review` | 发起审查（Redis 分布式锁防并发） |
| GET | `/api/projects/{id}/review-tasks` | 项目审查任务历史 |
| GET | `/api/review-tasks/{id}` | 任务状态 |
| POST | `/api/review-tasks/{id}/retry` | 失败任务重试 |
| POST | `/api/review-tasks/{id}/cancel` | 取消进行中任务 |
| GET | `/api/review-tasks/{id}/issues` | 问题清单 |
| PUT | `/api/review-tasks/{id}/issues/{issueId}/review` | 问题复核（确认/误报，ADMIN/REVIEWER） |
| PUT | `/api/review-tasks/{id}/issues/batch-review` | 批量复核（ADMIN/REVIEWER） |
| GET | `/api/review-tasks/{id}/issues/export` | 导出问题清单 Excel |
| GET | `/api/review-tasks/{id}/stream` | 审查进度（SSE） |
| GET | `/api/review-tasks/{id}/report` | 下载 Word 报告 |
| POST | `/api/chat/sessions` | 创建对话会话 |
| GET | `/api/chat/sessions` | 会话列表（普通用户仅本人） |
| GET | `/api/chat/sessions/{id}/messages` | 会话消息历史 |
| DELETE | `/api/chat/sessions/{id}` | 删除会话及消息 |
| POST | `/api/chat/stream` | 报告问答（SSE，自动落库问答消息） |
| GET | `/api/dashboard` | 全局统计看板（ADMIN） |
| GET | `/api/notifications` | 通知列表（本人） |
| GET | `/api/notifications/unread-count` | 未读通知数 |
| PUT | `/api/notifications/{id}/read` | 标记通知已读 |
| PUT | `/api/notifications/read-all` | 全部已读 |
| GET/PUT | `/api/admin/rules` | 规则配置（ADMIN） |
| GET/POST/PUT/DELETE | `/api/admin/knowledge` | 知识库管理（ADMIN，自动同步 RAG 索引） |
| GET/POST/PUT | `/api/admin/users` | 用户管理（ADMIN） |
| GET | `/api/admin/audit-logs` | 操作审计日志（ADMIN） |
| GET | `/api/admin/login-logs` | 登录日志（ADMIN） |
| GET | `/api/admin/online-users` | 在线用户（ADMIN） |
| POST | `/api/admin/online-users/{userId}/kick` | 强制下线（ADMIN） |

### Python AI 模块

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/v1/parse` | 解析文档 |
| POST | `/v1/review` | 规则审查 |
| POST | `/v1/retrieve` | 检索 |
| POST | `/v1/chat/stream` | RAG 问答 |
| POST | `/v1/report` | 生成 Word 报告 |
| POST | `/v1/knowledge/sync` | 重建知识库索引 |
| GET | `/health` | 健康检查 |

## 数据库（14 张表）

| 表 | 说明 |
|---|---|
| `sys_user` | 用户 |
| `sys_role` | 角色 |
| `sys_user_role` | 用户角色 |
| `bid_project` | 投标项目 |
| `bid_document` | 标书文件 |
| `review_task` | 审查任务 |
| `review_issue` | 问题清单 |
| `rule_config` | 规则配置 |
| `knowledge_doc` | 知识库文档 |
| `chat_session` | 对话会话 |
| `chat_message` | 对话消息（SSE 完成后写入问答与引用） |
| `audit_log` | 操作审计日志（AOP 异步落库） |
| `notification` | 站内通知 |
| `login_log` | 登录日志 |

> 审查规则参数来自 `rule_config` 表（`enabled=1` 的规则随 MQ 消息下发），未配置时使用代码内默认值。

## 核心链路（只做透这 3 条）

1. **上传 → 解析**：分片上传 + 秒传 + 断点续传 + PDF 页码/表格提取
2. **异步审查 → 推送**：RabbitMQ 派发 + 状态机 + SSE 推进度 + 失败重试
3. **RAG → Agent → 报告**：切分 + 混合检索 + Rerank + LangGraph 编排 + 引用定位

## 24 周计划

| 周 | 内容 |
|---|---|
| W1–2 | 骨架：Java 主服务 + Python 模块 + Docker Compose 跑通 |
| W3–4 | 上传 + 解析（PDF 页码/表格） |
| W5–6 | 规则引擎 + RAG + Agent |
| W7–8 | 部署 + 演示 + 简历打磨 |
