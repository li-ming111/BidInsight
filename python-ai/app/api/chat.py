import json

from fastapi import APIRouter, Depends
from fastapi.responses import StreamingResponse

from app.agents.chat_agent import build_chat_graph
from app.core.security import verify_internal
from app.schemas import ChatReq

router = APIRouter(prefix="/v1", tags=["chat"])


def _sse(event: str, data: dict) -> str:
    return f"event: {event}\ndata: {json.dumps(data, ensure_ascii=False)}\n\n"


@router.post("/chat/stream", dependencies=[Depends(verify_internal)])
def chat_stream(req: ChatReq) -> StreamingResponse:
    result = build_chat_graph().invoke({
        "question": req.question,
        "history": [m.model_dump() for m in req.history],
    })

    def events():
        yield _sse("context", {"documents": result.get("documents", [])})
        answer = result.get("answer", "")
        for i in range(0, len(answer), 40):
            yield _sse("answer", {"delta": answer[i:i + 40]})
        yield _sse("done", {"citations": result.get("citations", [])})

    return StreamingResponse(events(), media_type="text/event-stream")
