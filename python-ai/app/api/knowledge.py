from fastapi import APIRouter, Depends

from app.core.security import verify_internal
from app.rag.retriever import set_knowledge
from app.schemas import KnowledgeDocChunkCount, KnowledgeSyncReq, KnowledgeSyncResp

router = APIRouter(prefix="/v1", tags=["knowledge"])


@router.post("/knowledge/sync", response_model=KnowledgeSyncResp, dependencies=[Depends(verify_internal)])
def sync_knowledge(req: KnowledgeSyncReq) -> KnowledgeSyncResp:
    counts = set_knowledge([(doc.id, doc.title, doc.content) for doc in req.documents])
    return KnowledgeSyncResp(
        chunk_count=sum(count for _, count in counts),
        documents=[KnowledgeDocChunkCount(id=doc_id, chunk_count=count) for doc_id, count in counts],
    )
