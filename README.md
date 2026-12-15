# 标智审 BidGuard

> 投标文件智能审查平台 — 上传标书，自动解析、跑废标红线、检索法规、生成问题清单和修改建议。

## 技术栈

| 层 | 技术 | 版本 |
|---|---|---|
| Java | Java | 21 |
| 业务框架 | Spring Boot | 3.5 |
| AI（Java） | Spring AI | 1.x |
| ORM | MyBatis-Plus | 3.5.x |
| 鉴权 | Spring Security + JWT | |
| Python | Python | 3.12 |
| AI（Python） | FastAPI + LangChain + LangGraph | 0.3 / 1.x |
| 数据库 | MySQL 8 | |
| 缓存 | Redis 7 | |
| 向量库 | Milvus 2.5 | |
| 对象存储 | MinIO | |
| 消息队列 | RabbitMQ | |
| 文档解析 | PyMuPDF / pdfplumber / python-docx / PaddleOCR | |

## 模块拆分

### Java（Maven 多模块，4 个）

| 模块 | 职责 |
|---|---|
| bidguard-common | Result / PageResp / 异常 / 常量 / HMAC 工具 |
| bidguard-auth | 登录 / JWT / Spring Security / 用户 |
| bidguard-ai | 调 Python 客户端（REST/SSE）/ 内部回调接收 / 报告下载 |
| bidguard-business | 项目 / 文档 / 审查 / 对话（启动模块） |

依赖方向：`business → auth → common`，`business → ai → common`。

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
│   ├── bidguard-ai/                    # AI 编排
│   │   └── src/main/java/com/bidguard/ai/
│   │       ├── PythonAiClient.java     # WebClient 调 Python
│   │       ├── InternalCallbackController.java
│   │       └── HmacVerifier.java
│   └── bidguard-business/              # 业务 + 启动模块
│       └── src/main/
│           ├── java/com/bidguard/
│           │   ├── BidGuardApplication.java
│           │   ├── project/            # 项目 CRUD
│           │   ├── document/           # 分片上传
│           │   ├── review/             # 审查任务 + 状态机
│           │   └── chat/               # SSE 对话
│           └── resources/application.yml
├── python-ai/                          # FastAPI + LangChain + LangGraph
│   ├── pyproject.toml
│   ├── .env.example
│   ├── app/
│   │   ├── main.py
│   │   ├── core/                       # 配置 / LLM 工厂 / HMAC
│   │   ├── api/                        # parse / review / retrieve / chat / report
│   │   ├── agents/                     # 4 个 LangGraph Agent
│   │   │   ├── base.py
│   │   │   ├── parse_agent.py
│   │   │   ├── review_agent.py
│   │   │   ├── chat_agent.py
│   │   │   ├── report_agent.py
│   │   │   └── tools.py
│   │   ├── parser/                     # PyMuPDF / docx / OCR
│   │   ├── rules/                      # 6 条规则
│   │   ├── rag/                        # 切分 / embedding / 检索 / 重排
│   │   └── worker.py                   # RabbitMQ 消费者
│   └── tests/
└── docs/
    ├── design.md
    └── api.md
```

## 快速开始

### 1. 初始化数据库

```bash
mysql -uroot -p < sql/schema.sql
```

默认账号：`admin / admin123`

### 2. 启动基础设施

```bash
docker compose up -d mysql redis minio milvus rabbitmq
```

### 3. 启动 Python AI 模块

```bash
cd python-ai
cp .env.example .env
pip install -e .
uvicorn app.main:app --port 8000 --reload
```

Swagger: http://localhost:8000/docs

### 4. 启动 Java 主服务

```bash
cd java-service
mvn spring-boot:run -pl bidguard-business -am
```

Swagger: http://localhost:8080/swagger-ui.html

## 接口一览

### Java 主服务

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/auth/login` | 登录拿 JWT |
| POST | `/api/projects` | 创建项目 |
| GET | `/api/projects` | 项目列表 |
| POST | `/api/projects/{id}/documents` | 分片上传（init/upload/complete） |
| POST | `/api/projects/{id}/review` | 发起审查 |
| GET | `/api/review-tasks/{id}` | 任务状态 |
| GET | `/api/review-tasks/{id}/issues` | 问题清单 |
| GET | `/api/review-tasks/{id}/report` | 下载报告 |
| POST | `/api/chat/stream` | 报告问答（SSE） |

### Python AI 模块

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/v1/parse` | 解析文档 |
| POST | `/v1/review` | 规则审查 |
| POST | `/v1/retrieve` | 检索 |
| POST | `/v1/chat/stream` | RAG 问答 |
| GET | `/health` | 健康检查 |

## 数据库（11 张表）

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
| `chat_message` | 对话消息 |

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
