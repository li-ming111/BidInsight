import json

from app.core.security import sign_headers
from app.rag.retriever import retrieve, reset


def test_knowledge_sync_indexes_documents(client):
    reset()
    body = json.dumps(
        {"documents": [{"id": 1, "title": "测试法规", "content": "投标保证金不得超过招标项目估算价的百分之二"}]},
        ensure_ascii=False,
    ).encode("utf-8")
    headers = sign_headers(body)
    resp = client.post("/v1/knowledge/sync", content=body, headers={**headers, "Content-Type": "application/json"})
    assert resp.status_code == 200
    assert resp.json()["chunk_count"] >= 1

    docs = retrieve("投标保证金比例", top_k=3)
    assert any("保证金" in d.content for d in docs)
    assert any(d.chapter == "测试法规" for d in docs)


def test_knowledge_sync_requires_signature(client):
    resp = client.post("/v1/knowledge/sync", json={"documents": []})
    assert resp.status_code == 401
