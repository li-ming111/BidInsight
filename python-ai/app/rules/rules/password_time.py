import re
from datetime import datetime

from app.schemas import ParseResult, ReviewIssue

DATE_PATTERNS = [
    re.compile(r"(\d{4})\s*年\s*(\d{1,2})\s*月\s*(\d{1,2})\s*日"),
    re.compile(r"(\d{4})-(\d{1,2})-(\d{1,2})"),
]
VALIDITY_PATTERN = re.compile(r"有效期[为是：:]?\s*(\d+)\s*(?:个)?(?:日历)?天")


def _parse_date(text: str) -> datetime | None:
    for pattern in DATE_PATTERNS:
        m = pattern.search(text)
        if m:
            y, mo, d = map(int, m.groups())
            try:
                return datetime(y, mo, d)
            except ValueError:
                continue
    return None


def check(doc: ParseResult, config: dict) -> list[ReviewIssue]:
    deadline_raw = config.get("deadline")
    if not deadline_raw:
        return []
    deadline = datetime.fromisoformat(deadline_raw)
    max_days_before = int(config.get("maxDaysBeforeDeadline", 30))
    min_validity = int(config.get("minValidityDays", 90))
    issues: list[ReviewIssue] = []
    for page in doc.pages:
        if not page.text:
            continue
        date = _parse_date(page.text)
        if date and (deadline - date).days > max_days_before:
            issues.append(ReviewIssue(
                rule_code="PASSWORD_TIME",
                severity=2,
                page_no=page.page_no,
                content=f"投标函日期 {date:%Y-%m-%d} 早于投标截止时间 {deadline:%Y-%m-%d} 超过 {max_days_before} 天",
                suggestion="将投标函日期修改为接近投标截止时间的日期",
            ))
        m = VALIDITY_PATTERN.search(page.text)
        if m and int(m.group(1)) < min_validity:
            issues.append(ReviewIssue(
                rule_code="PASSWORD_TIME",
                severity=2,
                page_no=page.page_no,
                content=f"投标有效期 {m.group(1)} 天，少于要求的 {min_validity} 天",
                suggestion=f"将投标有效期延长至 {min_validity} 天及以上",
            ))
    return issues
