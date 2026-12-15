"""重排：本地无 bge-reranker 模型时做去重 + 分数截断，接口与模型重排保持一致。"""
from app.schemas import RetrievedDoc


def rerank(query: str, docs: list[RetrievedDoc], top_k: int = 5) -> list[RetrievedDoc]:
    seen: set[str] = set()
    result: list[RetrievedDoc] = []
    for doc in sorted(docs, key=lambda d: d.score, reverse=True):
        key = doc.content.strip()
        if not key or key in seen:
            continue
        seen.add(key)
        result.append(doc)
        if len(result) >= top_k:
            break
    return result
