"""报告 Agent：问题分组 → 摘要 → 渲染 Word。"""
from typing import Any, TypedDict

from langgraph.graph import END, StateGraph

from app.report.generator import SEVERITY_NAMES, generate_report


class ReportState(TypedDict, total=False):
    task_id: int | None
    project_name: str | None
    file_name: str | None
    issues: list[dict]
    groups: dict
    summary: str
    report_bytes: bytes


def _group_issues(state: ReportState) -> dict[str, Any]:
    groups: dict[int, list[dict]] = {1: [], 2: [], 3: []}
    for issue in state.get("issues") or []:
        groups.setdefault(issue.get("severity", 3), []).append(issue)
    return {"groups": groups}


def _llm_summary(state: ReportState) -> dict[str, Any]:
    groups = state["groups"]
    total = sum(len(v) for v in groups.values())
    parts = [f"共发现 {total} 个问题"] if total else ["未发现废标红线问题"]
    for level in (1, 2, 3):
        count = len(groups.get(level, []))
        if count:
            parts.append(f"{SEVERITY_NAMES[level]} {count} 个")
    return {"summary": "，".join(parts) + "。"}


def _render_docx(state: ReportState) -> dict[str, Any]:
    data = generate_report(
        issues=state.get("issues") or [],
        project_name=state.get("project_name"),
        file_name=state.get("file_name"),
        summary=state.get("summary", ""),
    )
    return {"report_bytes": data}


def build_report_graph():
    graph = StateGraph(ReportState)
    graph.add_node("group_issues", _group_issues)
    graph.add_node("llm_summary", _llm_summary)
    graph.add_node("render_docx", _render_docx)
    graph.set_entry_point("group_issues")
    graph.add_edge("group_issues", "llm_summary")
    graph.add_edge("llm_summary", "render_docx")
    graph.add_edge("render_docx", END)
    return graph.compile()
