import json

from app.agents.chat_agent import build_chat_graph
from app.agents.report_agent import build_report_graph
from app.agents.tools import check_qrcode, count_words, get_page_text, query_qualification
from app.core.security import sign_headers
from app.schemas import PageContent, ParseResult


def test_chat_agent_returns_answer_with_citations():
    result = build_chat_graph().invoke({"question": "投标有效期是多少天"})
    assert result["answer"]
    assert result["citations"]
    assert all("page_no" in c for c in result["citations"])


def test_chat_agent_uses_history_in_rewrite():
    result = build_chat_graph().invoke({
        "question": "具体多少天",
        "history": [{"role": "user", "content": "投标有效期"}, {"role": "assistant", "content": "请稍等"}],
    })
    assert "投标有效期" in result["rewritten"]
    assert result["answer"]


def test_report_agent_generates_docx():
    issues = [{
        "rule_code": "PAGE_LIMIT", "severity": 1, "chapter": "商务标", "page_no": 120,
        "content": "页数超限", "suggestion": "压缩至 300 页以内", "legal_basis": "招标文件第 5 条",
    }]
    result = build_report_graph().invoke({
        "issues": issues, "project_name": "演示项目", "file_name": "标书.pdf",
    })
    assert result["report_bytes"][:2] == b"PK"
    assert "共发现 1 个问题" in result["summary"]
    assert "致命 1 个" in result["summary"]


def test_tools():
    doc = ParseResult(page_count=1, pages=[PageContent(page_no=1, text="资质证书 编号 A123")])
    assert get_page_text(doc, 1) == "资质证书 编号 A123"
    assert count_words("a b  c") == 3
    assert query_qualification(doc)[0].page_no == 1
    assert check_qrcode(b"not-an-image") is False


def test_chat_stream_api(client):
    body = json.dumps({"question": "投标有效期", "session_id": 1, "history": []}, ensure_ascii=False).encode("utf-8")
    headers = sign_headers(body)
    resp = client.post("/v1/chat/stream", content=body, headers={**headers, "Content-Type": "application/json"})
    assert resp.status_code == 200
    assert "event: context" in resp.text
    assert "event: done" in resp.text


def test_report_api(client):
    body = json.dumps({
        "task_id": 1, "project_name": "P", "file_name": "f.pdf", "issues": [],
    }, ensure_ascii=False).encode("utf-8")
    headers = sign_headers(body)
    resp = client.post("/v1/report", content=body, headers={**headers, "Content-Type": "application/json"})
    assert resp.status_code == 200
    assert resp.content[:2] == b"PK"
