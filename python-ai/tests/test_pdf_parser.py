import hashlib
import hmac
import time

import fitz
import pytest
from fastapi import HTTPException
from fastapi.testclient import TestClient

from app.main import app
from app.parser.pdf_parser import parse_pdf


def _make_pdf(path, pages_text, toc=None):
    doc = fitz.open()
    for text in pages_text:
        page = doc.new_page()
        if text:
            page.insert_text((72, 100), text, fontname="china-s", fontsize=14)
    if toc:
        doc.set_toc(toc)
    doc.save(str(path))
    doc.close()


@pytest.fixture
def sample_pdf(tmp_path):
    path = tmp_path / "sample.pdf"
    _make_pdf(
        path,
        [
            "某项目投标文件 封面",
            "第一章 商务标 投标函 正文内容",
            "第二章 技术标 技术方案说明",
        ],
        toc=[[1, "第一章 商务标", 2], [1, "第二章 技术标", 3]],
    )
    return str(path)


def test_parse_pdf_page_count(sample_pdf):
    result = parse_pdf(sample_pdf)
    assert result.page_count == 3
    assert len(result.chapters) >= 1
    assert result.chapters[0].page_no == 1
    assert any("商务标" in c.title for c in result.chapters)
    assert any("技术标" in c.title for c in result.chapters)
    assert "投标函" in result.page_text(2)


def test_parse_scanned_pdf_has_chapters(tmp_path):
    path = tmp_path / "scanned.pdf"
    doc = fitz.open()
    page = doc.new_page()
    page.draw_rect(fitz.Rect(50, 50, 300, 200), color=(0, 0, 0), fill=(1, 1, 1))
    doc.save(str(path))
    doc.close()
    result = parse_pdf(str(path))
    assert result.page_count == 1
    assert len(result.chapters) >= 1


def test_parse_pdf_without_toc_detects_chapters(tmp_path):
    path = tmp_path / "notoc.pdf"
    _make_pdf(
        path,
        ["封面", "第一章 商务标\n商务标正文", "第二章 技术标\n技术方案"],
    )
    result = parse_pdf(str(path))
    assert result.page_count == 3
    titles = " ".join(c.title for c in result.chapters)
    assert "商务标" in titles
    assert "技术标" in titles


def test_verify_hmac_valid_and_invalid():
    from app.core.security import verify_hmac

    secret = "bidguard-internal-secret"
    body = b'{"hello":"world"}'
    ts = int(time.time())
    token = hmac.new(secret.encode(), body + str(ts).encode(), hashlib.sha256).hexdigest()
    verify_hmac(token, ts, body)

    with pytest.raises(HTTPException) as e:
        verify_hmac(token, ts - 1000, body)
    assert e.value.status_code == 401

    with pytest.raises(HTTPException) as e:
        verify_hmac("bad-token", ts, body)
    assert e.value.status_code == 401


def test_parse_endpoint_requires_hmac(sample_pdf):
    with TestClient(app) as client:
        r = client.post("/v1/parse", json={"document_id": 1, "file_path": sample_pdf, "file_name": "sample.pdf"})
        assert r.status_code == 401


def test_parse_endpoint_ok(sample_pdf):
    from app.core.config import get_settings

    secret = get_settings().internal_secret
    body = (
        '{"document_id": 99, "file_path": "' + sample_pdf.replace("\\", "\\\\") + '", "file_name": "sample.pdf"}'
    ).encode("utf-8")
    ts = int(time.time())
    token = hmac.new(secret.encode(), body + str(ts).encode(), hashlib.sha256).hexdigest()
    with TestClient(app) as client:
        r = client.post(
            "/v1/parse",
            content=body,
            headers={
                "Content-Type": "application/json",
                "X-Internal-Token": token,
                "X-Timestamp": str(ts),
                "X-Trace-Id": "test-trace",
            },
        )
        assert r.status_code == 200
        data = r.json()
        assert data["document_id"] == 99
        assert data["page_count"] == 3
        assert len(data["chapters"]) >= 1
