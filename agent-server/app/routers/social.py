"""Управление учётными записями соцсетей (токены шифруются Fernet)."""

import json
import logging

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.orm import Session

from ..database import get_db
from ..deps import get_current_device
from ..models import Device, SocialAccount
from ..schemas import SocialAccountCreate, SocialAccountOut
from ..security import encrypt_text

router = APIRouter(prefix="/social", tags=["social"])

audit_log = logging.getLogger("app.audit")


def _get_or_404(db: Session, account_id: int) -> SocialAccount:
    account = db.get(SocialAccount, account_id)
    if account is None:
        raise HTTPException(status_code=404, detail="Учётная запись не найдена")
    return account


@router.get("/accounts", response_model=list[SocialAccountOut])
def list_accounts(
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[SocialAccount]:
    return db.query(SocialAccount).order_by(SocialAccount.platform).all()


@router.post("/accounts", response_model=SocialAccountOut, status_code=status.HTTP_201_CREATED)
def create_account(
    payload: SocialAccountCreate,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> SocialAccount:
    encrypted = encrypt_text(json.dumps(payload.credential, ensure_ascii=False))
    account = SocialAccount(
        platform=payload.platform,
        name=payload.name,
        credential_enc=encrypted,
    )
    db.add(account)
    db.commit()
    db.refresh(account)
    return account


@router.delete("/accounts/{account_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_account(
    account_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> None:
    account = _get_or_404(db, account_id)
    audit_log.info(
        "social.delete_account account_id=%s platform=%s device=%s(%s)",
        account_id, account.platform, device.name, device.id,
    )
    db.delete(account)
    db.commit()
