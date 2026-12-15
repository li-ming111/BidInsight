from app.schemas import ParseResult, ReviewIssue

DEFAULT_CHAPTERS = ["投标函", "授权书"]


def check(doc: ParseResult, config: dict) -> list[ReviewIssue]:
    keywords = config.get("requiredChapters") or DEFAULT_CHAPTERS
    issues: list[ReviewIssue] = []
    for i, ch in enumerate(doc.chapters):
        if not any(k in ch.title for k in keywords):
            continue
        end = doc.chapters[i + 1].page_no if i + 1 < len(doc.chapters) else doc.page_count + 1
        pages = [p for p in doc.pages if ch.page_no <= p.page_no < end]
        if not pages:
            continue
        if not any(p.image_count > 0 for p in pages):
            issues.append(ReviewIssue(
                rule_code="SIGNATURE",
                severity=2,
                chapter=ch.title,
                page_no=ch.page_no,
                content=f"「{ch.title}」未检测到签字或盖章图像",
                suggestion="在对应页面补充法定代表人签字与单位公章",
            ))
    return issues
