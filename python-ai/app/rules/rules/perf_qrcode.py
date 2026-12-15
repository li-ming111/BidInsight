import numpy as np

from app.schemas import ParseResult, ReviewIssue

CHAPTER_KEYWORD = "业绩"


def _has_qrcode(image_bytes: bytes) -> bool:
    try:
        import cv2

        img = cv2.imdecode(np.frombuffer(image_bytes, dtype=np.uint8), cv2.IMREAD_COLOR)
        if img is None:
            return False
        text, _, _ = cv2.QRCodeDetector().detectAndDecode(img)
        return bool(text)
    except Exception:
        return False


def check(doc: ParseResult, config: dict) -> list[ReviewIssue]:
    keyword = config.get("chapterKeyword", CHAPTER_KEYWORD)
    issues: list[ReviewIssue] = []
    for i, ch in enumerate(doc.chapters):
        if keyword not in ch.title:
            continue
        end = doc.chapters[i + 1].page_no if i + 1 < len(doc.chapters) else doc.page_count + 1
        pages = [p for p in doc.pages if ch.page_no <= p.page_no < end]
        if not any(_has_qrcode(img) for p in pages for img in p.images):
            issues.append(ReviewIssue(
                rule_code="PERF_QRCODE",
                severity=1,
                chapter=ch.title,
                page_no=ch.page_no,
                content=f"「{ch.title}」未检测到业绩合同二维码",
                suggestion="在业绩合同页补充可扫描的验真二维码",
            ))
    return issues
