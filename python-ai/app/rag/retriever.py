import math
from collections import Counter
from pathlib import Path

from app.rag.embedding import embed_text, embed_texts, tokenize
from app.rag.splitter import Chunk, split_by_chapter, split_text
from app.schemas import ParseResult, RetrievedDoc

KNOWLEDGE_DIR = Path(__file__).resolve().parents[2] / "data" / "knowledge"
BM25_K1 = 1.5
BM25_B = 0.75
DENSE_WEIGHT = 0.5


class HybridRetriever:
    """向量余弦 + BM25 混合召回，内存索引，进程内单例。"""

    def __init__(self) -> None:
        self._chunks: list[Chunk] = []
        self._vectors: list[list[float]] = []
        self._counts: list[Counter] = []
        self._df: Counter = Counter()
        self._avg_len = 0.0

    def __len__(self) -> int:
        return len(self._chunks)

    def add(self, chunks: list[Chunk]) -> None:
        if not chunks:
            return
        self._vectors.extend(embed_texts([c.content for c in chunks]))
        for chunk in chunks:
            counts = Counter(tokenize(chunk.content))
            self._counts.append(counts)
            self._df.update(counts.keys())
        self._chunks.extend(chunks)
        total = sum(sum(c.values()) for c in self._counts)
        self._avg_len = total / len(self._counts)

    def search(self, query: str, top_k: int = 5) -> list[RetrievedDoc]:
        if not self._chunks or not query.strip() or top_k <= 0:
            return []
        qvec = embed_text(query)
        qtokens = tokenize(query)
        dense = [sum(a * b for a, b in zip(qvec, v)) for v in self._vectors]
        lexical = [self._bm25(qtokens, i) for i in range(len(self._chunks))]
        max_lexical = max(lexical) or 1.0
        scored = [
            (DENSE_WEIGHT * max(d, 0.0) + (1 - DENSE_WEIGHT) * (lexical[i] / max_lexical), chunk)
            for i, (d, chunk) in enumerate(zip(dense, self._chunks))
        ]
        scored.sort(key=lambda item: item[0], reverse=True)
        return [
            RetrievedDoc(content=chunk.content, page_no=chunk.page_no, chapter=chunk.chapter, score=round(score, 4))
            for score, chunk in scored[:top_k]
        ]

    def _bm25(self, qtokens: list[str], index: int) -> float:
        counts = self._counts[index]
        length = sum(counts.values())
        total = len(self._chunks)
        score = 0.0
        for token in qtokens:
            tf = counts.get(token, 0)
            if tf == 0:
                continue
            df = self._df.get(token, 0)
            idf = math.log(1 + (total - df + 0.5) / (df + 0.5))
            score += idf * tf * (BM25_K1 + 1) / (
                tf + BM25_K1 * (1 - BM25_B + BM25_B * length / (self._avg_len or 1.0))
            )
        return score


_retriever: HybridRetriever | None = None


def get_retriever() -> HybridRetriever:
    global _retriever
    if _retriever is None:
        _retriever = HybridRetriever()
        _retriever.add(_knowledge_chunks())
    return _retriever


def _knowledge_chunks() -> list[Chunk]:
    if not KNOWLEDGE_DIR.exists():
        return []
    chunks: list[Chunk] = []
    for path in sorted(KNOWLEDGE_DIR.glob("*.txt")):
        for piece in split_text(path.read_text(encoding="utf-8")):
            chunks.append(Chunk(content=piece, chapter=path.stem))
    return chunks


def retrieve(query: str, top_k: int = 5) -> list[RetrievedDoc]:
    return get_retriever().search(query, top_k)


def set_knowledge(documents: list[tuple[int | None, str, str]]) -> list[tuple[int | None, int]]:
    """以「内置法规文件 + 管理端推送文档」重建知识索引，返回每个文档的切片数。"""
    global _retriever
    chunks = _knowledge_chunks()
    counts: list[tuple[int | None, int]] = []
    for doc_id, title, content in documents:
        pieces = split_text(content)
        counts.append((doc_id, len(pieces)))
        for piece in pieces:
            chunks.append(Chunk(content=piece, chapter=title))
    _retriever = HybridRetriever()
    _retriever.add(chunks)
    return counts


def index_document(doc: ParseResult) -> int:
    chunks = split_by_chapter(doc)
    get_retriever().add(chunks)
    return len(chunks)


def reset() -> None:
    global _retriever
    _retriever = None
