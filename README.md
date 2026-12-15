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

## 目录结构

```
bidguard/
├── docker-compose.yml
├── README.md
├── sql/
│   └── schema.sql                      # 建表 + 初始化数据
├── java-service/                       # Spring Boot 3.5 + Java 21
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/bidguard/
│       │   ├── BidGuardApplication.java
│       │   ├── common/                 # 统一响应、异常、拦截器
│       │   │   ├── Result.java
│       │   │   ├── BizException.java
│       │   │   └── GlobalExceptionHandler.java
│       │   ├── config/                 # 配置
│       │   │   ├── SecurityConfig.java
│       │   │   ├── MybatisPlusConfig.java
│       │   │   ├── MinioConfig.java
│       │   │   ├── RabbitMQConfig.java
│       │   │   └── WebClientConfig.java
│       │   ├── auth/                   # 鉴权
│       │   │   ├── AuthController.java
│       │   │   ├── AuthService.java
│       │   │   └── JwtUtil.java
│       │   ├── project/                # 项目
│       │   │   ├── ProjectController.java
│       │   │   ├── ProjectService.java
│       │   │   ├── ProjectMapper.java
│       │   │   ├── entity/BidProject.java
│       │   │   └── dto/
│       │   ├── document/               # 文档（分片上传）
│       │   │   ├── DocumentController.java
│       │   │   ├── DocumentService.java
│       │   │   └── dto/
│       │   ├── review/                 # 审查
│       │   │   ├── ReviewController.java
│       │   │   ├── ReviewService.java
│       │   │   └── dto/
│       │   ├── chat/                   # 对话（SSE）
│       │   │   ├── ChatController.java
│       │   │   └── ChatService.java
│       │   └── ai/                     # Python 客户端
│       │       ├── AiClient.java
│       │       └── dto/
│       └── resources/
│           ├── application.yml
│           └── mapper/                 # MyBatis XML
├── python-ai/                          # FastAPI + LangChain + LangGraph
│   ├── pyproject.toml
│   ├── .env.example
│   └── app/
│       ├── main.py
│       ├── core/
│       │   ├── config.py
│       │   └── security.py             # HMAC 内部鉴权
│       ├── api/
│       │   ├── parse.py
│       │   ├── review.py
│       │   ├── retrieve.py
│       │   └── chat.py
│       ├── parser/                     # 文档解析
│       │   ├── pdf_parser.py
│       │   ├── docx_parser.py
│       │   └── ocr_parser.py
│       ├── rules/                      # 规则引擎
│       │   ├── engine.py
│       │   └── rules/
│       │       ├── page_limit.py
│       │       ├── toc_order.py
│       │       ├── perf_qrcode.py
│       │       ├── mix_bind.py
│       │       ├── password_time.py
│       │       └── signature.py
│       ├── rag/                        # RAG
│       │   ├── splitter.py
│       │   ├── embedding.py
│       │   ├── retriever.py
│       │   └── reranker.py
│       └── agent/                      # LangGraph
│           ├── graph.py
│           └── tools.py
└── docs/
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
mvn spring-boot:run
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
