import hashlib
import hmac
import time
import uuid

from fastapi import HTTPException, Request

from app.core.config import get_settings


def verify_hmac(token: str, timestamp: int, body: bytes) -> None:
    if abs(time.time() - timestamp) > 300:
        raise HTTPException(401, "timestamp expired")
    secret = get_settings().internal_secret
    expected = hmac.new(secret.encode(), body + str(timestamp).encode(), hashlib.sha256).hexdigest()
    if not token or not hmac.compare_digest(expected, token):
        raise HTTPException(401, "invalid token")


async def verify_internal(request: Request) -> None:
    body = await request.body()
    token = request.headers.get("X-Internal-Token", "")
    raw_ts = request.headers.get("X-Timestamp", "0")
    try:
        timestamp = int(raw_ts)
    except ValueError:
        raise HTTPException(401, "invalid timestamp")
    verify_hmac(token, timestamp, body)


def sign_headers(body: bytes, timestamp: int | None = None) -> dict[str, str]:
    settings = get_settings()
    ts = int(time.time()) if timestamp is None else timestamp
    token = hmac.new(settings.internal_secret.encode(), body + str(ts).encode(), hashlib.sha256).hexdigest()
    return {
        "X-Internal-Token": token,
        "X-Timestamp": str(ts),
        "X-Trace-Id": str(uuid.uuid4()),
    }
