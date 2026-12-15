"""问答 Agent：改写问题 → 检索法规 → 生成回答（带引用）。"""
import json
import urllib.request
from typing import Any, TypedDict

from langgraph.graph import END, StateGraph

from app.core.config import get_settings
from app.rag.reranker import rerank
from app.rag.retriever import retrieve


class ChatState(TypedDict, total=False):
    question: str
    history: list[dict]
    rewritten: str
    documents: list[dict]
    answer: str
    citations: list[dict]


def _rewrite(state: ChatState) -> dict[str, Any]:
    question = state["question"].strip()
    history = state.get("history") or []
    last_user = next((m.get("content", "") for m in reversed(history) if m.get("role") == "user"), "")
    return {"rewritten": f"{last_user} {question}".strip() if last_user else question}


def _retrieve(state: ChatState) -> dict[str, Any]:
    docs = rerank(state["rewritten"], retrieve(state["rewritten"], top_k=5), top_k=5)
    return {"documents": [d.model_dump() for d in docs]}


def _generate(state: ChatState) -> dict[str, Any]:
    documents = state.get("documents") or []
    citations = [
        {"page_no": d.get("page_no"), "chapter": d.get("chapter"), "snippet": d.get("content", "")[:120]}
        for d in documents
    ]
    answer = _llm_answer(state["question"], documents) or _template_answer(documents)
    return {"answer": answer, "citations": citations}


def _llm_answer(question: str, documents: list[dict]) -> str | None:
    settings = get_settings()
    if not settings.openai_api_key:
        return None
    context = "\n".join(d.get("content", "") for d in documents)
    payload = {
        "model": settings.llm_model,
        "messages": [
            {"role": "system", "content": "你是投标文件审查助手，只依据给定法规条款回答，并注明页码。"},
            {"role": "user", "content": f"法规条款：\n{context}\n\n问题：{question}"},
        ],
    }
    request = urllib.request.Request(
        f"{settings.openai_base_url.rstrip('/')}/chat/completions",
        data=json.dumps(payload, ensure_ascii=False).encode("utf-8"),
        headers={
            "Content-Type": "application/json",
            "Authorization": f"Bearer {settings.openai_api_key}",
        },
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            data = json.loads(response.read())
        return data["choices"][0]["message"]["content"]
    except Exception:
        return None


def _template_answer(documents: list[dict]) -> str:
    if not documents:
        return "未在知识库中检索到与问题相关的法规条款，请补充知识库后重试。"
    lines = ["根据检索到的法规与招标文件要求："]
    for i, d in enumerate(documents[:3], 1):
        snippet = d.get("content", "").replace("\n", " ")[:150]
        source = d.get("chapter") or ""
        page = f"（第 {d['page_no']} 页）" if d.get("page_no") else ""
        lines.append(f"{i}. {snippet} {source}{page}")
    lines.append("建议结合上述条款核对投标文件相应章节。")
    return "\n".join(lines)


def build_chat_graph():
    graph = StateGraph(ChatState)
    graph.add_node("rewrite_query", _rewrite)
    graph.add_node("retrieve", _retrieve)
    graph.add_node("generate", _generate)
    graph.set_entry_point("rewrite_query")
    graph.add_edge("rewrite_query", "retrieve")
    graph.add_edge("retrieve", "generate")
    graph.add_edge("generate", END)
    return graph.compile()
