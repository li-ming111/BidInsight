from app.schemas import ParseResult, ReviewIssue


def check(doc: ParseResult, config: dict) -> list[ReviewIssue]:
    max_pages = int(config.get("maxPages", 300))
    min_pages = int(config.get("minPages", 0))
    if doc.page_count > max_pages:
        return [ReviewIssue(
            rule_code="PAGE_LIMIT",
            severity=1,
            page_no=doc.page_count,
            content=f"标书共 {doc.page_count} 页，超过上限 {max_pages} 页",
            suggestion=f"压缩至 {max_pages} 页以内，删除重复或非必要内容",
        )]
    if min_pages and doc.page_count < min_pages:
        return [ReviewIssue(
            rule_code="PAGE_LIMIT",
            severity=1,
            page_no=doc.page_count,
            content=f"标书共 {doc.page_count} 页，少于最低要求 {min_pages} 页",
            suggestion=f"补充内容至 {min_pages} 页以上",
        )]
    return []
