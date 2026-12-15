"""审查 Agent：硬规则 → LLM 语义审查 → 合并去重。"""
from typing import Any, TypedDict

from langgraph.graph import END, StateGraph

from app.core.config import get_settings
from app.rules.engine import run_rules
from app.schemas import ParseResult, ReviewIssue, RuleConfig


class ReviewState(TypedDict, total=False):
    doc: ParseResult
    rules: list[RuleConfig]
    issues: list[ReviewIssue]


def _hard_rules(state: ReviewState) -> dict[str, Any]:
    return {"issues": run_rules(state["doc"], state.get("rules", []))}


def _llm_semantic(state: ReviewState) -> dict[str, Any]:
    settings = get_settings()
    if not getattr(settings, "openai_api_key", None):
        return {}
    # 语义审查需接入 LLM 后启用，硬规则结果不受影响
    return {}


def _merge_dedup(state: ReviewState) -> dict[str, Any]:
    seen: set[tuple] = set()
    merged: list[ReviewIssue] = []
    for issue in state.get("issues", []):
        key = (issue.rule_code, issue.page_no, issue.content)
        if key in seen:
            continue
        seen.add(key)
        merged.append(issue)
    return {"issues": merged}


def build_review_graph():
    graph = StateGraph(ReviewState)
    graph.add_node("hard_rules", _hard_rules)
    graph.add_node("llm_semantic", _llm_semantic)
    graph.add_node("merge_dedup", _merge_dedup)
    graph.set_entry_point("hard_rules")
    graph.add_edge("hard_rules", "llm_semantic")
    graph.add_edge("llm_semantic", "merge_dedup")
    graph.add_edge("merge_dedup", END)
    return graph.compile()
