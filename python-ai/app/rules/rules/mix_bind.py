from app.schemas import ParseResult, ReviewIssue

CATEGORIES = ["商务标", "技术标", "报价标"]


def check(doc: ParseResult, config: dict) -> list[ReviewIssue]:
    categories = config.get("categories") or CATEGORIES
    issues: list[ReviewIssue] = []
    for cat in categories:
        idxs = [i for i, ch in enumerate(doc.chapters) if cat in ch.title]
        if len(idxs) < 2:
            continue
        if idxs != list(range(idxs[0], idxs[-1] + 1)):
            second = doc.chapters[idxs[1]]
            issues.append(ReviewIssue(
                rule_code="MIX_BIND",
                severity=1,
                chapter=second.title,
                page_no=second.page_no,
                content=f"「{cat}」内容分散在多处（第 {idxs[0] + 1}、{idxs[1] + 1} 章），存在商务/技术混装",
                suggestion=f"将「{cat}」内容合并装订，与其它分册分开",
            ))
    return issues
