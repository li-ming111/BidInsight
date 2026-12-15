from fastapi import APIRouter, Depends

from app.core.security import verify_internal
from app.rag.retriever import retrieve
from app.schemas import RetrieveReq, RetrieveResp

router = APIRouter(prefix="/v1", tags=["retrieve"])


@router.post("/retrieve", response_model=RetrieveResp, dependencies=[Depends(verify_internal)])
def retrieve_docs(req: RetrieveReq) -> RetrieveResp:
    return RetrieveResp(documents=retrieve(req.query, req.top_k))
