from fastapi import APIRouter, Depends, HTTPException

from app.agents.review_agent import build_review_graph
from app.core.security import verify_internal
from app.core.store import get_doc
from app.schemas import ReviewReq, ReviewResp, RuleConfig

router = APIRouter(prefix="/v1", tags=["review"])


@router.post("/review", response_model=ReviewResp, dependencies=[Depends(verify_internal)])
def review(req: ReviewReq) -> ReviewResp:
    doc = get_doc(req.document_id)
    if doc is None:
        raise HTTPException(404, "文档未解析，请先调用 /v1/parse")
    rules = req.rules or [RuleConfig(code=code) for code in req.rule_codes]
    result = build_review_graph().invoke({"doc": doc, "rules": rules})
    return ReviewResp(document_id=req.document_id, issues=result.get("issues", []))
