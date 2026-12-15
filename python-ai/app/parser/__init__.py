from app.parser.docx_parser import parse_docx
from app.parser.pdf_parser import parse_pdf
from app.schemas import ParseResult


def parse_document(file_path: str, file_name: str = "", document_id: int | None = None) -> ParseResult:
    lower = (file_name or file_path).lower()
    if lower.endswith(".pdf"):
        return parse_pdf(file_path, document_id=document_id, file_name=file_name or None)
    if lower.endswith(".docx") or lower.endswith(".doc"):
        return parse_docx(file_path, document_id=document_id, file_name=file_name or None)
    raise ValueError("不支持的文件类型，仅支持 PDF / DOCX")
