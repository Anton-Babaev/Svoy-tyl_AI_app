"""Эндпоинт обработки голосовой команды (текст уже распознан на телефоне)."""

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session

from ..config import get_settings
from ..database import get_db
from ..deps import get_current_device
from ..models import Device
from ..rate_limit import RateLimiter
from ..schemas import AgentCommandIn
from ..services import agent as agent_service

router = APIRouter(prefix="/agent", tags=["agent"])

settings = get_settings()

command_limiter = RateLimiter(max_requests=settings.COMMAND_RATE_LIMIT, window_seconds=60)


@router.post("/command")
def run_command(
    payload: AgentCommandIn,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> dict:
    if not command_limiter.allow(f"device:{device.id}"):
        raise HTTPException(status_code=429, detail="Слишком много команд. Подождите минуту.")
    if not settings.DEEPSEEK_API_KEY:
        raise HTTPException(status_code=503, detail="Агент не настроен: DEEPSEEK_API_KEY отсутствует")
    result = agent_service.run_agent(db, payload.transcript)
    return result
