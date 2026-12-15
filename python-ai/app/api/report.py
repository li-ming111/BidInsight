from fastapi import APIRouter, Depends
from fastapi.responses import Response

from app.agents.report_agent import build_report_graph
from app.core.security import verify_internal
from app.schemas import ReportReq

DOCX_MEDIA_TYPE = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

router = APIRouter(prefix="/v1", tags=["report"])


@router.post("/report", dependencies=[Depends(verify_internal)])
def report(req: ReportReq) -> Response:
    result = build_report_graph().invoke({
        "task_id": req.task_id,
        "project_name": req.project_name,
        "file_name": req.file_name,
        "issues": [i.model_dump() for i in req.issues],
    })
    return Response(
        content=result["report_bytes"],
        media_type=DOCX_MEDIA_TYPE,
        headers={"Content-Disposition": "attachment; filename=review-report.docx"},
    )
