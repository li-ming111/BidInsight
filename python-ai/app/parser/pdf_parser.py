import os
import re

import fitz
import httpx

from app.parser.ocr_parser import ocr_available, ocr_pdf_page
from app.schemas import Chapter, PageContent, ParseResult

MAX_IMAGES_PER_PAGE = 3
MAX_HEADING_LEN = 50

HEADING_RE = re.compile(
    r"^\s*("
    r"第[一二三四五六七八九十百零\d]+\s*[章节篇部分].*"
    r"|(商务标|技术标|报价标|商务部分|技术部分|报价部分|投标函|法定代表人授权书|业绩|资格证明文件|目录)([\s:：].*)?"
    r")\s*$"
)


def load_bytes(path: str) -> bytes:
    if path.startswith(("http://", "https://")):
        resp = httpx.get(path, timeout=120, follow_redirects=True)
        resp.raise_for_status()
        return resp.content
    with open(path, "rb") as f:
        return f.read()


def _detect_chapters(pages: list[PageContent]) -> list[Chapter]:
    chapters: list[Chapter] = []
    for page in pages:
        for line in page.text.splitlines():
            s = line.strip()
            if not s or len(s) > MAX_HEADING_LEN:
                continue
            if HEADING_RE.match(s):
                title = s[:48]
                if chapters and chapters[-1].title == title:
                    continue
                chapters.append(Chapter(title=title, page_no=page.page_no, level=1))
    return chapters


def _ensure_chapters(chapters: list[Chapter], pages: list[PageContent], page_count: int) -> list[Chapter]:
    chapters = sorted(chapters, key=lambda c: c.page_no)
    if not chapters:
        has_text = any(p.text.strip() for p in pages)
        if has_text:
            chapters = [Chapter(title="正文", page_no=1, level=1)]
        else:
            chapters = [Chapter(title=f"第{p}页（扫描件）", page_no=p, level=1) for p in range(1, page_count + 1)]
    if not chapters:
        chapters = [Chapter(title="空白文档", page_no=1, level=1)]
    if chapters[0].page_no != 1:
        chapters.insert(0, Chapter(title="封面", page_no=1, level=1))
    return chapters


def parse_pdf(path: str, document_id: int | None = None, file_name: str | None = None) -> ParseResult:
    content = load_bytes(path)
    doc = fitz.open(stream=content, filetype="pdf")
    try:
        page_count = doc.page_count
        pages: list[PageContent] = []
        any_text = False
        used_ocr = False
        can_ocr = ocr_available()
        for i in range(page_count):
            page = doc.load_page(i)
            text = page.get_text("text") or ""
            if not text.strip() and can_ocr:
                text = ocr_pdf_page(page)
                if text.strip():
                    used_ocr = True
            text = text.strip()
            if text:
                any_text = True

            images: list[bytes] = []
            image_count = 0
            try:
                infos = page.get_images(full=True)
                image_count = len(infos)
                for info in infos[:MAX_IMAGES_PER_PAGE]:
                    xref = info[0]
                    try:
                        extracted = doc.extract_image(xref)
                        img_bytes = extracted.get("image") if extracted else None
                        if img_bytes:
                            images.append(img_bytes)
                    except Exception:
                        continue
            except Exception:
                pass
            pages.append(
                PageContent(page_no=i + 1, text=text, image_count=image_count, images=images)
            )

        toc = doc.get_toc(simple=True) or []
        chapters: list[Chapter] = []
        for entry in toc:
            if len(entry) >= 3:
                level, title, page_no = entry[0], str(entry[1]).strip(), int(entry[2])
                chapters.append(Chapter(title=title, page_no=page_no if page_no > 0 else 1, level=max(1, int(level))))
        if not chapters:
            chapters = _detect_chapters(pages)
        chapters = _ensure_chapters(chapters, pages, page_count)
        return ParseResult(
            document_id=document_id,
            file_name=file_name or os.path.basename(path.split("?")[0]),
            file_type="pdf",
            page_count=page_count,
            chapters=chapters,
            pages=pages,
            has_text_layer=any_text,
            used_ocr=used_ocr,
        )
    finally:
        doc.close()
