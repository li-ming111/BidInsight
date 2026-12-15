from fastapi import FastAPI

from app.core.config import get_settings

settings = get_settings()

app = FastAPI(title="标智审 BidGuard AI", version="1.0.0")


@app.get("/health")
def health() -> dict:
    return {"status": "ok"}
