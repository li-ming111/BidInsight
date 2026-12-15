from app.schemas import ParseResult, ReviewIssue

DEFAULT_ORDER = ["商务标", "技术标", "报价标"]


def check(doc: ParseResult, config: dict) -> list[ReviewIssue]:
    required = config.get("requiredOrder") or DEFAULT_ORDER
    issues: list[ReviewIssue] = []
    positions: list[tuple[str, int]] = []
    for item in required:
        idx = next((i for i, ch in enumerate(doc.chapters) if item in ch.title), None)
        if idx is None:
            issues.append(ReviewIssue(
                rule_code="TOC_ORDER",
                severity=1,
                content=f"缺少「{item}」章节",
                suggestion=f"补充「{item}」章节并按招标文件要求排序",
            ))
        else:
            positions.append((item, idx))
    if len(positions) >= 2:
        actual = [idx for _, idx in positions]
        if actual != sorted(actual):
            first = doc.chapters[positions[0][1]]
            issues.append(ReviewIssue(
                rule_code="TOC_ORDER",
                severity=1,
                chapter=first.title,
                page_no=first.page_no,
                content="章节顺序错误：" + " → ".join(item for item, _ in positions),
                suggestion="按「" + " → ".join(required) + "」顺序重新编排目录",
            ))
    return issues
