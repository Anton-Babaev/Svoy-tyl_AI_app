"""Эндпоинт обработки голосовой команды (текст уже распознан на телефоне)."""

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session

from ..config import get_settings
from ..database import get_db
from ..deps import get_current_device
from ..models import Device
from ..schemas import AgentCommandIn
from ..services import agent as agent_service

router = APIRouter(prefix="/agent", tags=["agent"])

settings = get_settings()


@router.post("/command")
def run_command(
    payload: AgentCommandIn,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> dict:
    if not settings.DEEPSEEK_API_KEY:
        raise HTTPException(status_code=503, detail="Агент не настроен: DEEPSEEK_API_KEY отсутствует")
    result = agent_service.run_agent(db, payload.transcript)
    return result
