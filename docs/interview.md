# BidInsight 标勘智审 — 项目讲解稿

> 用途：面试自述、项目复盘、简历对齐。所有数字与实现均可在代码中验证。

## 一句话

投标文件智能审查平台：上传标书后自动解析、跑 6 条废标红线、检索法规生成问题清单，支持审查进度推送与报告问答，最终导出 Word 审查报告。

## 30 秒版本

> 这是一个 Java + Python 双语言的后端项目。Java 用 Spring Boot 4 模块负责业务、鉴权、状态机和唯一写库；Python 用 FastAPI + LangGraph 做文档解析、规则审查、RAG 问答和报告生成。长任务走 RabbitMQ 异步化，进度用 SSE 实时推送，两端之间用 HMAC-SHA256 做内部鉴权。共 14 张表、6 条硬规则、100 个自动化测试。

## 2 分钟版本

**背景**：投标文件动辄两三百页，人工审查容易漏掉"页数超限、目录乱序、签章缺失"这类废标红线，一旦漏检直接出局。

**架构**（见 README 架构图）：

- Java 侧拆 4 个 Maven 模块，依赖单向 `business → auth/ai → common`，business 是唯一启动模块、唯一写库方；
- Python 侧拆 4 个 LangGraph Agent：解析、审查、问答、报告，每个 Agent 是独立的 StateGraph，可单独测试；
- 中间件：MySQL 存业务数据，Redis 存上传会话与分片状态，MinIO 存文件，RabbitMQ 削峰。

**三条链路**：

1. **上传 → 解析**：分片上传 + 文件哈希秒传 + 断点续传，MinIO 合并分片；Python 用 PyMuPDF 提取页码和章节树，扫描件走 OCR 兜底。
2. **异步审查 → 推送**：Java 创建任务后发 MQ 消息（规则参数从 `rule_config` 表读取），Worker 消费后回调 Java 推进状态机，前端通过 SSE 实时看到 `parsing → parsed → reviewing → done`。
3. **RAG → 报告**：问题清单按级别分组，生成 Word 报告；报告问答走"问题改写 → 混合检索 → 生成"，回答带页码引用，问答记录落库。

**结果**：本地全链路可跑，`scripts/demo.sh` 一条命令完成登录→建项目→上传→审查→报告→问答；Java 65 个测试 + Python 35 个测试全绿。

## 三个核心难点（STAR）

### 难点 1：Java↔Python 内部接口的鉴权与防重放

- **问题**：Python 回调 Java 的内部接口不能暴露给公网，也不能只靠内网 IP 信任。
- **方案**：`X-Internal-Token = HMAC-SHA256(secret, body + timestamp)`，配合 `X-Timestamp` 做 300 秒时间窗校验，`X-Trace-Id` 串联日志；Java 侧 `HmacSigner` 与 Python 侧 `sign_headers` 用同一份参考签名做字节级对齐测试。
- **细节**：签名必须对**原始字节**计算，所以 Java 的 `PythonAiClient` 统一先序列化成 `byte[]` 再签名、再发送，避免"序列化两次结果不一致"的坑；回调报文非法 JSON 返回 400 而不是 500。

### 难点 2：审查状态机的幂等与消息可靠性

- **问题**：MQ 至少一次投递，回调可能乱序、重复；Worker 崩了任务不能永远卡在"审查中"。
- **方案**：
  - 状态只进不退：`next < current` 直接忽略，`current >= 3` 终态直接返回；进度取 `max(current, incoming)`；
  - 问题清单在 `done` 时"先删后插"，重复回调不会产生重复数据；
  - Worker 侧：业务失败先回调 `failed`；如果连失败回调都发不出去（Java 不可达），按 `redelivered` 标记重投一次，再失败才丢弃并打错误日志，避免死循环。
- **验证**：`ReviewFlowTest.callback_is_idempotent` 覆盖"先 done 后 parsing"的乱序场景。

### 难点 3：RAG 检索的工程降级

- **问题**：演示环境拉不动 Milvus 镜像，但不能因此砍掉 RAG 功能。
- **方案**：把检索抽象成 `HybridRetriever` 接口，默认实现用 256 维哈希向量（字符/词 n-gram 哈希）+ 手写 BM25（k1=1.5, b=0.75），两路各 0.5 权重加权；`embed_texts` 签名与 bge-m3 对齐，生产环境换模型不用改调用方。
- **代价**：索引在进程内存，必须单 worker 运行——这一点写进了 README 的"已知限制"，面试时主动说，比被问出来好。

## 技术选型追问

| 追问 | 回答要点 |
|---|---|
| 为什么 Java + Python 双语言？ | 企业业务、权限、状态机用 Java 生态成熟；文档解析、OCR、LLM 编排用 Python 生态成熟。拆分后各取所长，代价是运维复杂度和跨语言契约 |
| 为什么不用微服务？ | 当前是单人项目，4 个 Maven 模块已经做到职责隔离和依赖单向；拆微服务会引入注册中心、链路追踪、分布式事务，收益不抵成本。模块边界留好了，后续按模块拆服务成本低 |
| 为什么 RabbitMQ 不用 Kafka？ | 场景是低频长任务（一次审查几分钟），要的是可靠投递和单条重试，不需要 Kafka 的吞吐和分区顺序；RabbitMQ 的 ack/nack + prefetch=1 更直接 |
| 为什么 Python 不直接写库？ | 服务边界：Java 是唯一写库方，Python 无状态、算完回调。好处是数据一致性只在一处保证，Python 可以水平扩容 |
| 为什么用 SSE 不用 WebSocket？ | 审查进度和问答都是服务端单向推送，SSE 基于 HTTP、自动重连、实现更轻；双向需求出现再换 |
| 为什么规则不交给 LLM？ | 页数、目录顺序、二维码这类是确定性判断，代码算得准且可解释、可测试；LLM 只做语义补充，且没有 key 时自动降级为纯规则 |
| 状态机怎么保证幂等？ | 只进不退 + 终态短路 + 进度取 max + 问题清单删后插，四条规则覆盖重复和乱序 |
| 内存索引怎么扩展？ | 换 Milvus/pgvector 只需替换 `HybridRetriever` 实现；解析结果从进程内存换 Redis 后即可多 worker |
| 上传大文件怎么处理？ | 分片上传，Redis 记录已传分片支持断点续传；小于 5MB 直接内存合并，否则走 MinIO compose；文件哈希命中直接秒传 |
| 怎么保证回调安全？ | HMAC 签名 + 时间窗 + 常量时间比较（`MessageDigest.isEqual` / `hmac.compare_digest`），防重放防篡改 |

## 量化结果

- 4 个 Java 模块、4 个 LangGraph Agent、14 张表、6 条废标规则
- 100 个自动化测试（Java 65 + Python 35），全绿
- 端到端演示：6 页样例标书检出 8 个问题，报告生成 + SSE 问答一次通过

## 简历 Bullet（可直接用）

> BidInsight 标勘智审｜Java + Python 投标文件智能审查平台
> - 设计 Java 4 模块（common/auth/ai/business）与 Python 4 Agent（解析/审查/问答/报告）双端架构，依赖单向、Java 唯一写库，Python 无状态可水平扩容；
> - 实现 HMAC-SHA256 内部鉴权（时间窗防重放）与审查状态机（只进不退 + 终态短路 + 进度单调），回调幂等由集成测试覆盖；
> - 基于 RabbitMQ 异步化长任务，SSE 实时推送审查进度；实现分片上传、哈希秒传与断点续传；
> - 实现 6 条废标硬规则引擎（规则参数配置化）与 RAG 混合检索（向量 + BM25 加权、可替换向量库），支持无 LLM Key 降级；
> - 100 个自动化测试全绿，Docker Compose 一键启动，演示脚本一条命令跑通全链路。

## 高频追问清单

1. 回调乱序了怎么办？→ 状态只进不退，`done` 后到达的 `parsing` 被忽略（有测试）。
2. Worker 挂了任务怎么办？→ 消息未 ack 会重投；失败回调也失败时重投一次后丢弃并告警，任务状态保留在最后阶段，可人工重试。
3. 报告生成失败怎么排查？→ `X-Trace-Id` 贯穿 Java 日志和 Python 日志。
4. 规则改了要发版吗？→ 不用，`rule_config` 表里改 `config_json`，下次审查生效。
5. 秒传原理？→ 前端算文件 SHA-256，`init` 时命中同项目同哈希直接返回 `instant-{docId}`。
6. 测试怎么隔离？→ 集成测试直连本地 MySQL/Redis/MinIO/RabbitMQ，用随机哈希造数据，不依赖执行顺序。
7. 这个项目你最大的收获？→ 跨语言契约的坑（序列化字节、字段命名、时间格式）必须在边界处统一收口，否则每个调用方都要踩一遍。
