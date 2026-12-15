from pydantic import BaseModel

from app.schemas import ParseResult


class Chunk(BaseModel):
    content: str
    page_no: int | None = None
    chapter: str | None = None


def split_text(text: str, chunk_size: int = 500, overlap: int = 50) -> list[str]:
    text = text.strip()
    if not text:
        return []
    if len(text) <= chunk_size:
        return [text]
    chunks: list[str] = []
    start = 0
    while start < len(text):
        end = min(start + chunk_size, len(text))
        chunks.append(text[start:end])
        if end == len(text):
            break
        start = end - overlap
    return chunks


def split_by_chapter(doc: ParseResult, chunk_size: int = 500, overlap: int = 50) -> list[Chunk]:
    chunks: list[Chunk] = []
    if not doc.chapters:
        for page in doc.pages:
            for piece in split_text(page.text, chunk_size, overlap):
                chunks.append(Chunk(content=piece, page_no=page.page_no))
        return chunks
    for i, ch in enumerate(doc.chapters):
        end = doc.chapters[i + 1].page_no if i + 1 < len(doc.chapters) else doc.page_count + 1
        for page in doc.pages:
            if ch.page_no <= page.page_no < end:
                for piece in split_text(page.text, chunk_size, overlap):
                    chunks.append(Chunk(content=piece, page_no=page.page_no, chapter=ch.title))
    return chunks
