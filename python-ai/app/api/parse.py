from fastapi import APIRouter, Depends, HTTPException

from app.core.security import verify_internal
from app.core.store import put_doc
from app.parser import parse_document
from app.schemas import ParseReq, ParseResp

router = APIRouter(prefix="/v1", tags=["parse"])


@router.post("/parse", response_model=ParseResp, dependencies=[Depends(verify_internal)])
def parse(req: ParseReq) -> ParseResp:
    try:
        result = parse_document(req.file_path, req.file_name, req.document_id)
    except ValueError as e:
        raise HTTPException(400, str(e))
    except FileNotFoundError:
        raise HTTPException(404, "文件不存在")
    except Exception as e:
        raise HTTPException(500, f"解析失败: {e}")
    put_doc(req.document_id, result)
    return ParseResp(document_id=req.document_id, page_count=result.page_count, chapters=result.chapters)
