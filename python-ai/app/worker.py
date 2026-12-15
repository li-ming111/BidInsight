"""审查任务 Worker：消费 RabbitMQ 消息，串联解析与审查 Agent，回写 Java。

消息体（Java ReviewService.start 发送）：
    taskId, projectId, documentId, fileName, objectPath, presignedUrl, rules[]
"""
import json
import os
import tempfile
import urllib.request

import pika

from app.agents.review_agent import build_review_graph
from app.core.config import get_settings
from app.core.security import sign_headers
from app.core.store import put_doc
from app.parser import parse_document
from app.schemas import RuleConfig


def _callback(task_id: int, stage: str, progress: int, *, error_message: str | None = None,
              page_count: int | None = None, issues: list | None = None) -> None:
    settings = get_settings()
    payload = {
        "task_id": task_id,
        "stage": stage,
        "progress": progress,
        "error_message": error_message,
        "page_count": page_count,
        "issues": [i.model_dump() for i in (issues or [])],
    }
    body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    headers = sign_headers(body)
    headers["Content-Type"] = "application/json"
    request = urllib.request.Request(
        f"{settings.java_callback_url}/internal/review/{task_id}/callback",
        data=body,
        headers=headers,
        method="POST",
    )
    with urllib.request.urlopen(request, timeout=10) as response:
        response.read()


def _download(url: str, file_name: str) -> str:
    suffix = os.path.splitext(file_name)[1] or ".pdf"
    with urllib.request.urlopen(url, timeout=60) as response:
        data = response.read()
    fd, path = tempfile.mkstemp(suffix=suffix)
    with os.fdopen(fd, "wb") as f:
        f.write(data)
    return path


def process_message(message: dict) -> None:
    task_id = int(message["taskId"])
    document_id = int(message["documentId"])
    try:
        _callback(task_id, "parsing", 10)
        local_path = _download(message["presignedUrl"], message.get("fileName", ""))
        try:
            doc = parse_document(local_path, message.get("fileName", ""), document_id)
        finally:
            os.unlink(local_path)
        put_doc(document_id, doc)
        _callback(task_id, "parsed", 40, page_count=doc.page_count)

        _callback(task_id, "reviewing", 60)
        rules = [RuleConfig(**r) for r in message.get("rules", [])]
        result = build_review_graph().invoke({"doc": doc, "rules": rules})
        _callback(task_id, "done", 100, page_count=doc.page_count, issues=result.get("issues", []))
    except Exception as e:
        _callback(task_id, "failed", 0, error_message=str(e)[:1000])


def main() -> None:
    settings = get_settings()
    credentials = pika.PlainCredentials(settings.rabbitmq_user, settings.rabbitmq_password)
    connection = pika.BlockingConnection(pika.ConnectionParameters(
        host=settings.rabbitmq_host,
        port=settings.rabbitmq_port,
        credentials=credentials,
        heartbeat=30,
    ))
    channel = connection.channel()
    channel.queue_declare(queue=settings.review_queue, durable=True)
    channel.basic_qos(prefetch_count=1)

    def on_message(ch, method, properties, body: bytes) -> None:
        try:
            process_message(json.loads(body))
            ch.basic_ack(method.delivery_tag)
        except Exception as e:
            print(f"[worker] 消息处理失败: {e}")
            ch.basic_nack(method.delivery_tag, requeue=False)

    channel.basic_consume(queue=settings.review_queue, on_message_callback=on_message)
    print(f"[worker] 等待审查任务: {settings.review_queue}")
    channel.start_consuming()


if __name__ == "__main__":
    main()
