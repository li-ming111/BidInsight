import io
import os

from docx import Document

from app.parser.pdf_parser import HEADING_RE, _ensure_chapters, load_bytes
from app.schemas import Chapter, PageContent, ParseResult

LINES_PER_PAGE = 40


def parse_docx(path: str, document_id: int | None = None, file_name: str | None = None) -> ParseResult:
    content = load_bytes(path)
    doc = Document(io.BytesIO(content))
    lines: list[str] = []
    chapters: list[Chapter] = []
    for para in doc.paragraphs:
        text = (para.text or "").strip()
        if not text:
            continue
        page_no = max(1, (len(lines) // LINES_PER_PAGE) + 1)
        style_name = (para.style.name if para.style is not None else "") or ""
        if style_name.lower().startswith("heading") or HEADING_RE.match(text[:50]):
            chapter = Chapter(title=text[:48], page_no=page_no, level=1)
            if not chapters or chapters[-1].title != chapter.title:
                chapters.append(chapter)
        lines.append(text)
    for table in doc.tables:
        for row in table.rows:
            cells = [c.text.strip() for c in row.cells if c.text and c.text.strip()]
            if cells:
                lines.append(" | ".join(cells))

    if not lines:
        pages = [PageContent(page_no=1, text="")]
        page_count = 1
    else:
        pages = []
        for start in range(0, len(lines), LINES_PER_PAGE):
            page_no = start // LINES_PER_PAGE + 1
            pages.append(PageContent(page_no=page_no, text="\n".join(lines[start:start + LINES_PER_PAGE])))
        page_count = len(pages)

    chapters = _ensure_chapters(chapters, pages, page_count)
    return ParseResult(
        document_id=document_id,
        file_name=file_name or os.path.basename(path),
        file_type="docx",
        page_count=page_count,
        chapters=chapters,
        pages=pages,
        has_text_layer=bool(lines),
        used_ocr=False,
    )
