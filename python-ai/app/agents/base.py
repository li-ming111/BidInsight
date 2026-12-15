"""Agent 基类：统一 State 定义与图构建入口。"""
from typing import Any, TypedDict

from langgraph.graph import StateGraph


class AgentState(TypedDict, total=False):
    task_id: int
    trace_id: str
    payload: dict[str, Any]
    result: dict[str, Any]
    error: str


def new_graph() -> StateGraph:
    return StateGraph(AgentState)
