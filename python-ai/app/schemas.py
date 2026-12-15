from pydantic import BaseModel, Field


class Chapter(BaseModel):
    title: str
    page_no: int
    level: int = 1


class PageContent(BaseModel):
    page_no: int
    text: str = ""
    image_count: int = 0
    images: list[bytes] = Field(default_factory=list, exclude=True)


class ParseResult(BaseModel):
    document_id: int | None = None
    file_name: str = ""
    file_type: str = "pdf"
    page_count: int = 0
    chapters: list[Chapter] = Field(default_factory=list)
    pages: list[PageContent] = Field(default_factory=list)
    has_text_layer: bool = True
    used_ocr: bool = False

    def page_text(self, page_no: int) -> str:
        for p in self.pages:
            if p.page_no == page_no:
                return p.text
        return ""

    def full_text(self) -> str:
        return "\n".join(p.text for p in self.pages if p.text)

    def chapter_text(self, title_keyword: str) -> str:
        parts: list[str] = []
        for i, ch in enumerate(self.chapters):
            if title_keyword in ch.title:
                end = self.chapters[i + 1].page_no if i + 1 < len(self.chapters) else self.page_count + 1
                for p in self.pages:
                    if ch.page_no <= p.page_no < end:
                        parts.append(p.text)
        return "\n".join(t for t in parts if t)

    def pages_in_chapter(self, title_keyword: str) -> list[PageContent]:
        result: list[PageContent] = []
        for i, ch in enumerate(self.chapters):
            if title_keyword in ch.title:
                end = self.chapters[i + 1].page_no if i + 1 < len(self.chapters) else self.page_count + 1
                result.extend(p for p in self.pages if ch.page_no <= p.page_no < end)
        return result


class ParseReq(BaseModel):
    document_id: int
    file_path: str
    file_name: str


class ParseResp(BaseModel):
    document_id: int
    page_count: int
    chapters: list[Chapter]


class RuleConfig(BaseModel):
    code: str
    config: dict = Field(default_factory=dict)


class ReviewReq(BaseModel):
    document_id: int
    rule_codes: list[str] = Field(default_factory=list)
    rules: list[RuleConfig] = Field(default_factory=list)


class ReviewIssue(BaseModel):
    rule_code: str
    severity: int = Field(ge=1, le=3)
    chapter: str | None = None
    page_no: int | None = None
    content: str
    suggestion: str
    legal_basis: str | None = None


class ReviewResp(BaseModel):
    document_id: int
    issues: list[ReviewIssue]


class RetrieveReq(BaseModel):
    query: str
    top_k: int = 5


class KnowledgeDoc(BaseModel):
    id: int | None = None
    title: str
    content: str


class KnowledgeDocChunkCount(BaseModel):
    id: int | None = None
    chunk_count: int


class KnowledgeSyncReq(BaseModel):
    documents: list[KnowledgeDoc] = Field(default_factory=list)


class KnowledgeSyncResp(BaseModel):
    chunk_count: int
    documents: list[KnowledgeDocChunkCount] = Field(default_factory=list)


class RetrievedDoc(BaseModel):
    content: str
    page_no: int | None = None
    chapter: str | None = None
    score: float


class RetrieveResp(BaseModel):
    documents: list[RetrievedDoc]


class ChatMessage(BaseModel):
    role: str
    content: str


class ChatReq(BaseModel):
    question: str
    session_id: int
    history: list[ChatMessage] = Field(default_factory=list)


class ReportReq(BaseModel):
    task_id: int | None = None
    project_name: str | None = None
    file_name: str | None = None
    issues: list[ReviewIssue] = Field(default_factory=list)


class CallbackReq(BaseModel):
    task_id: int
    stage: str
    progress: int = 0
    error_message: str | None = None
    page_count: int | None = None
    issues: list[ReviewIssue] = Field(default_factory=list)
