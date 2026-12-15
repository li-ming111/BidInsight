import json

from app.core.security import sign_headers
from app.rag.reranker import rerank
from app.rag.retriever import HybridRetriever, reset, retrieve
from app.rag.splitter import Chunk, split_by_chapter, split_text
from app.schemas import Chapter, PageContent, ParseResult, RetrievedDoc


def _doc() -> ParseResult:
    return ParseResult(
        document_id=1,
        file_name="投标文件.pdf",
        page_count=3,
        chapters=[Chapter(title="第一章 商务标", page_no=1), Chapter(title="第二章 技术标", page_no=2)],
        pages=[
            PageContent(page_no=1, text="商务标 投标函 报价"),
            PageContent(page_no=2, text="技术标 施工方案"),
            PageContent(page_no=3, text="技术标 售后服务"),
        ],
    )


def test_split_text_overlap():
    chunks = split_text("一" * 1200, chunk_size=500, overlap=50)
    assert len(chunks) == 3
    assert all(len(c) <= 500 for c in chunks)


def test_split_by_chapter_keeps_metadata():
    chunks = split_by_chapter(_doc())
    assert [c.chapter for c in chunks] == ["第一章 商务标", "第二章 技术标", "第二章 技术标"]
    assert [c.page_no for c in chunks] == [1, 2, 3]


def test_hybrid_retriever_ranks_relevant_first():
    retriever = HybridRetriever()
    retriever.add([
        Chunk(content="投标文件总页数不得超过三百页", page_no=10, chapter="编制要求"),
        Chunk(content="投标有效期为九十日历天", page_no=11, chapter="编制要求"),
        Chunk(content="业绩合同应附可扫描验证的二维码", page_no=12, chapter="编制要求"),
    ])
    docs = retriever.search("页数限制是多少", top_k=2)
    assert len(docs) == 2
    assert "页数" in docs[0].content
    assert docs[0].page_no == 10
    assert all(d.score >= 0 for d in docs)


def test_retrieve_seeded_knowledge():
    reset()
    docs = retrieve("投标有效期多少天", top_k=3)
    assert docs
    assert len(docs) <= 3
    assert any("有效期" in d.content for d in docs)
    assert all(d.score >= 0 for d in docs)


def test_retrieve_blank_query_returns_empty():
    reset()
    assert retrieve("   ") == []


def test_rerank_dedup_and_top_k():
    docs = [
        RetrievedDoc(content="A", score=0.9),
        RetrievedDoc(content="A", score=0.8),
        RetrievedDoc(content="B", score=0.7),
    ]
    assert [d.content for d in rerank("q", docs, top_k=5)] == ["A", "B"]


def test_retrieve_api(client):
    body = json.dumps({"query": "投标有效期", "top_k": 5}, ensure_ascii=False).encode("utf-8")
    headers = sign_headers(body)
    resp = client.post("/v1/retrieve", content=body, headers={**headers, "Content-Type": "application/json"})
    assert resp.status_code == 200
    documents = resp.json()["documents"]
    assert len(documents) <= 5
    assert all(d["score"] >= 0 for d in documents)
