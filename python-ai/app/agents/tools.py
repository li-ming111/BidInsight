"""Agent 可复用工具：页面取文、字数统计、二维码检测、资质关键词检索。"""
from app.rules.rules.perf_qrcode import has_qrcode
from app.schemas import PageContent, ParseResult


def get_page_text(doc: ParseResult, page_no: int) -> str:
    return doc.page_text(page_no)


def count_words(text: str) -> int:
    return len([c for c in text if not c.isspace()])


def check_qrcode(image_bytes: bytes) -> bool:
    return has_qrcode(image_bytes)


def query_qualification(doc: ParseResult, keyword: str = "资质") -> list[PageContent]:
    return [p for p in doc.pages if keyword in p.text]
