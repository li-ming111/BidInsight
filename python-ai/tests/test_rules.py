import io

import qrcode
from PIL import Image

from app.rules.engine import run_rules
from app.schemas import Chapter, PageContent, ParseResult, RuleConfig


def _doc(page_count=10, chapters=None, pages=None):
    return ParseResult(
        page_count=page_count,
        chapters=chapters or [],
        pages=pages or [],
    )


def _qr_png() -> bytes:
    img = qrcode.make("https://bidguard.example.com/perf/123")
    buf = io.BytesIO()
    img.save(buf, format="PNG")
    return buf.getvalue()


def test_page_limit_exceeded():
    doc = _doc(page_count=320)
    issues = run_rules(doc, [RuleConfig(code="PAGE_LIMIT", config={"maxPages": 300})])
    assert len(issues) == 1
    assert issues[0].rule_code == "PAGE_LIMIT"
    assert issues[0].severity == 1
    assert "320" in issues[0].content


def test_page_limit_ok():
    doc = _doc(page_count=300)
    issues = run_rules(doc, [RuleConfig(code="PAGE_LIMIT", config={"maxPages": 300})])
    assert issues == []


def test_toc_order_wrong():
    chapters = [
        Chapter(title="第一章 技术标", page_no=2),
        Chapter(title="第二章 商务标", page_no=20),
        Chapter(title="第三章 报价标", page_no=40),
    ]
    doc = _doc(page_count=50, chapters=chapters)
    issues = run_rules(
        doc, [RuleConfig(code="TOC_ORDER", config={"requiredOrder": ["商务标", "技术标", "报价标"]})]
    )
    assert len(issues) == 1
    assert issues[0].rule_code == "TOC_ORDER"
    assert issues[0].severity == 1
    assert "顺序" in issues[0].content


def test_toc_order_missing_chapter():
    chapters = [Chapter(title="第一章 商务标", page_no=1)]
    doc = _doc(page_count=10, chapters=chapters)
    issues = run_rules(
        doc, [RuleConfig(code="TOC_ORDER", config={"requiredOrder": ["商务标", "技术标", "报价标"]})]
    )
    assert len(issues) == 2
    assert all(i.severity == 1 for i in issues)


def test_perf_qrcode_missing():
    chapters = [Chapter(title="第三章 业绩", page_no=3)]
    pages = [PageContent(page_no=3, text="业绩合同一", image_count=0, images=[])]
    doc = _doc(page_count=10, chapters=chapters, pages=pages)
    issues = run_rules(doc, [RuleConfig(code="PERF_QRCODE")])
    assert len(issues) == 1
    assert issues[0].rule_code == "PERF_QRCODE"
    assert issues[0].severity == 1
    assert issues[0].page_no == 3


def test_perf_qrcode_present():
    chapters = [Chapter(title="第三章 业绩", page_no=3)]
    pages = [PageContent(page_no=3, text="业绩合同一", image_count=1, images=[_qr_png()])]
    doc = _doc(page_count=10, chapters=chapters, pages=pages)
    issues = run_rules(doc, [RuleConfig(code="PERF_QRCODE")])
    assert issues == []


def test_mix_bind_detected():
    chapters = [
        Chapter(title="第一章 商务标", page_no=1),
        Chapter(title="第二章 技术标", page_no=10),
        Chapter(title="第三章 商务标补充材料", page_no=30),
    ]
    doc = _doc(page_count=40, chapters=chapters)
    issues = run_rules(doc, [RuleConfig(code="MIX_BIND")])
    assert len(issues) == 1
    assert issues[0].rule_code == "MIX_BIND"
    assert issues[0].severity == 1
    assert issues[0].page_no == 30


def test_mix_bind_ok():
    chapters = [
        Chapter(title="第一章 商务标", page_no=1),
        Chapter(title="第二章 技术标", page_no=10),
        Chapter(title="第三章 报价标", page_no=30),
    ]
    doc = _doc(page_count=40, chapters=chapters)
    issues = run_rules(doc, [RuleConfig(code="MIX_BIND")])
    assert issues == []


def test_password_time_issue():
    chapters = [
        Chapter(title="第一章 投标函", page_no=1),
        Chapter(title="第二章 技术标", page_no=5),
    ]
    pages = [
        PageContent(page_no=1, text="投标函\n致：某招标人\n我方投标有效期为60天。\n日期：2026年1月5日"),
    ]
    doc = _doc(page_count=10, chapters=chapters, pages=pages)
    issues = run_rules(
        doc,
        [
            RuleConfig(
                code="PASSWORD_TIME",
                config={"deadline": "2026-06-30 09:00:00", "maxDaysBeforeDeadline": 30, "minValidityDays": 90},
            )
        ],
    )
    assert len(issues) == 2
    assert all(i.rule_code == "PASSWORD_TIME" and i.severity == 2 for i in issues)
    assert any("2026年" in i.content or "2026-01-05" in i.content for i in issues)
    assert any("有效期" in i.content for i in issues)


def test_password_time_ok():
    chapters = [Chapter(title="第一章 投标函", page_no=1)]
    pages = [
        PageContent(page_no=1, text="投标函\n投标有效期为90天。\n日期：2026年6月20日"),
    ]
    doc = _doc(page_count=10, chapters=chapters, pages=pages)
    issues = run_rules(
        doc,
        [
            RuleConfig(
                code="PASSWORD_TIME",
                config={"deadline": "2026-06-30 09:00:00", "maxDaysBeforeDeadline": 30, "minValidityDays": 90},
            )
        ],
    )
    assert issues == []


def test_signature_missing():
    chapters = [
        Chapter(title="第一章 投标函", page_no=1),
        Chapter(title="第二章 法定代表人授权书", page_no=2),
    ]
    pages = [
        PageContent(page_no=1, text="投标函正文", image_count=0),
        PageContent(page_no=2, text="授权书正文", image_count=0),
    ]
    doc = _doc(page_count=10, chapters=chapters, pages=pages)
    issues = run_rules(doc, [RuleConfig(code="SIGNATURE")])
    assert len(issues) == 2
    assert all(i.rule_code == "SIGNATURE" and i.severity == 2 for i in issues)
    assert {i.page_no for i in issues} == {1, 2}


def test_signature_present():
    chapters = [
        Chapter(title="第一章 投标函", page_no=1),
        Chapter(title="第二章 法定代表人授权书", page_no=2),
    ]
    pages = [
        PageContent(page_no=1, text="投标函正文", image_count=1, images=[b"seal"]),
        PageContent(page_no=2, text="授权书正文", image_count=1, images=[b"sign"]),
    ]
    doc = _doc(page_count=10, chapters=chapters, pages=pages)
    issues = run_rules(doc, [RuleConfig(code="SIGNATURE")])
    assert issues == []


def test_run_rules_all_by_default():
    chapters = [
        Chapter(title="第一章 技术标", page_no=1),
        Chapter(title="第二章 商务标", page_no=2),
        Chapter(title="第三章 报价标", page_no=3),
    ]
    doc = _doc(page_count=5, chapters=chapters)
    issues = run_rules(doc, [])
    codes = {i.rule_code for i in issues}
    assert "PAGE_LIMIT" in codes
    assert "TOC_ORDER" in codes
