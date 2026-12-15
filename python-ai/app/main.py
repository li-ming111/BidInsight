from fastapi import FastAPI

from app.api.chat import router as chat_router
from app.api.knowledge import router as knowledge_router
from app.api.parse import router as parse_router
from app.api.report import router as report_router
from app.api.retrieve import router as retrieve_router
from app.api.review import router as review_router
from app.core.config import get_settings

settings = get_settings()

app = FastAPI(title="标智审 BidGuard AI", version="1.0.0")


@app.get("/health")
def health() -> dict:
    return {"status": "ok"}


app.include_router(parse_router)
app.include_router(review_router)
app.include_router(retrieve_router)
app.include_router(chat_router)
app.include_router(report_router)
app.include_router(knowledge_router)
