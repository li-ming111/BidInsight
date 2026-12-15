from io import BytesIO

from docx import Document

SEVERITY_NAMES = {1: "致命", 2: "严重", 3: "一般"}
HEADERS = ["序号", "级别", "规则", "页码", "问题描述", "修改建议"]


def generate_report(*, issues: list[dict], project_name: str | None = None,
                    file_name: str | None = None, summary: str = "") -> bytes:
    doc = Document()
    doc.add_heading("标智审 · 投标文件审查报告", level=0)
    doc.add_paragraph(f"项目名称：{project_name or '-'}")
    doc.add_paragraph(f"审查文件：{file_name or '-'}")
    doc.add_paragraph(f"审查结论：{summary or '未发现问题。'}")

    doc.add_heading("问题清单", level=1)
    table = doc.add_table(rows=1, cols=len(HEADERS))
    table.style = "Table Grid"
    for cell, text in zip(table.rows[0].cells, HEADERS):
        cell.text = text
    for i, issue in enumerate(issues, 1):
        row = table.add_row().cells
        row[0].text = str(i)
        row[1].text = SEVERITY_NAMES.get(issue.get("severity", 3), "一般")
        row[2].text = issue.get("rule_code", "")
        row[3].text = str(issue.get("page_no") or "-")
        row[4].text = issue.get("content", "")
        row[5].text = issue.get("suggestion", "")

    doc.add_heading("法规依据", level=1)
    basis = [issue for issue in issues if issue.get("legal_basis")]
    if basis:
        for issue in basis:
            doc.add_paragraph(f"{issue.get('rule_code')}：{issue['legal_basis']}", style="List Bullet")
    else:
        doc.add_paragraph("无")

    buffer = BytesIO()
    doc.save(buffer)
    return buffer.getvalue()
