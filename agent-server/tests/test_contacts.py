"""Тесты бэкапа контактов: создание, список, скачивание (расшифровка), удаление."""

CONTACTS = [
    {"name": "Антон", "phone": "+79990000000"},
    {"name": "Иван", "phone": "+79991111111"},
]


def test_create_backup(client, auth_headers):
    r = client.post(
        "/contacts/backup",
        json={"contacts": CONTACTS, "source": "android"},
        headers=auth_headers,
    )
    assert r.status_code == 201, r.text
    data = r.json()
    assert data["contact_count"] == 2
    assert data["size_bytes"] > 0
    assert data["sha256"]


def test_list_backups(client, auth_headers):
    client.post(
        "/contacts/backup",
        json={"contacts": CONTACTS},
        headers=auth_headers,
    )
    r = client.get("/contacts/backup", headers=auth_headers)
    assert r.status_code == 200
    assert len(r.json()) == 1
    assert r.json()[0]["contact_count"] == 2


def test_download_backup_decrypts_correctly(client, auth_headers):
    created = client.post(
        "/contacts/backup",
        json={"contacts": CONTACTS},
        headers=auth_headers,
    ).json()

    r = client.get(f"/contacts/backup/{created['id']}", headers=auth_headers)
    assert r.status_code == 200, r.text
    data = r.json()
    assert data["id"] == created["id"]
    # контакты расшифровываются обратно в исходный вид
    assert data["contacts"] == CONTACTS
    assert data["contacts"][0]["name"] == "Антон"


def test_delete_backup(client, auth_headers):
    created = client.post(
        "/contacts/backup",
        json={"contacts": CONTACTS},
        headers=auth_headers,
    ).json()

    r = client.delete(f"/contacts/backup/{created['id']}", headers=auth_headers)
    assert r.status_code == 204

    # скачивание удалённого бэкапа — 404
    gone = client.get(f"/contacts/backup/{created['id']}", headers=auth_headers)
    assert gone.status_code == 404
