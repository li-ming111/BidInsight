# 标智审演示指南

## 1. 启动依赖

| 组件 | 本地方式 | Docker 方式 |
| --- | --- | --- |
| MySQL 8 | `mysql -uroot -proot` 执行 `sql/schema.sql` | `docker compose up -d mysql` |
| MinIO | `tools/minio.exe server tools/minio-data --console-address :9001` | `docker compose up -d minio` |
| Redis | — | `docker compose up -d redis` |
| RabbitMQ | — | `docker compose up -d rabbitmq` |

## 2. 启动服务

```bash
# Python AI 服务
cd python-ai
pip install -r requirements.txt
uvicorn app.main:app --port 8000

# 审查 Worker（消费 MQ，回调 Java）
cd python-ai
python -m app.worker

# Java 服务
cd java-service
mvn -q -DskipTests package
java -jar bidguard-business/target/bidguard-business-*.jar
```

或一键起全栈：`docker compose up -d --build`（需可拉取 maven/python 基础镜像）。

## 3. 生成样例并跑演示

```bash
python scripts/gen_sample.py   # 生成 scripts/sample/标书样例.pdf
bash scripts/demo.sh
```

预期输出（节选）：

```
==> 发起审查
==> 轮询审查状态 (taskId=1)
    status=3 progress=100%
==> 问题清单
共 4 个问题：致命 2 个，严重 2 个
  [致命] PERF_QRCODE 第 4 页 - 「业绩」未检测到业绩合同二维码
  [致命] PAGE_LIMIT 第 6 页 - 标书共 6 页，少于最低要求 100 页
  [严重] SIGNATURE 第 2 页 - 「投标函」未检测到签字或盖章图像
  [严重] SIGNATURE 第 6 页 - 「法定代表人授权书」未检测到签字或盖章图像
```

## 4. 报告与问答

```bash
# 生成 Word 审查报告（HMAC 内部接口）
curl -X POST http://localhost:8000/v1/report -H 'Content-Type: application/json' \
  -H "X-Timestamp: $(date +%s)" -H "X-Internal-Token: <签名>" \
  -d '{"task_id":1,"project_name":"演示项目","file_name":"标书样例.pdf","issues":[]}' -o report.docx

# 报告问答（SSE，经 Java 转发）
curl -N -X POST http://localhost:8080/api/chat/stream \
  -H "Authorization: Bearer <token>" -H 'Content-Type: application/json' \
  -d '{"sessionId":1,"question":"投标有效期是多少天"}'
```

## 5. 审查进度推送

```bash
curl -N http://localhost:8080/api/review-tasks/1/stream -H "Authorization: Bearer <token>"
# event: progress  data: {"taskId":1,"status":2,"progress":60}
# event: done      data: {}
```
