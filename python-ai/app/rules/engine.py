from app.rules.rules import (
    mix_bind,
    page_limit,
    password_time,
    perf_qrcode,
    signature,
    toc_order,
)
from app.schemas import ParseResult, ReviewIssue, RuleConfig

DEFAULT_CONFIGS: dict[str, dict] = {
    "PAGE_LIMIT": {"maxPages": 300, "minPages": 100},
    "TOC_ORDER": {"requiredOrder": ["商务标", "技术标", "报价标"]},
    "PERF_QRCODE": {},
    "MIX_BIND": {},
    "PASSWORD_TIME": {},
    "SIGNATURE": {"requiredChapters": ["投标函", "授权书"]},
}

_RULES = {
    "PAGE_LIMIT": page_limit.check,
    "TOC_ORDER": toc_order.check,
    "PERF_QRCODE": perf_qrcode.check,
    "MIX_BIND": mix_bind.check,
    "PASSWORD_TIME": password_time.check,
    "SIGNATURE": signature.check,
}


def run_rules(doc: ParseResult, rules: list[RuleConfig]) -> list[ReviewIssue]:
    if rules:
        configs = {r.code: {**DEFAULT_CONFIGS.get(r.code, {}), **r.config} for r in rules}
    else:
        configs = dict(DEFAULT_CONFIGS)
    issues: list[ReviewIssue] = []
    for code, config in configs.items():
        checker = _RULES.get(code)
        if checker is None:
            continue
        issues.extend(checker(doc, config))
    return issues
