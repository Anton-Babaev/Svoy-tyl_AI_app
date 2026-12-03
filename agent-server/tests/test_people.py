"""Тесты личной CRM (сохранённые контакты)."""


def test_save_person_info_tool(session):
    from app.models import Person
    from app.services.tools import tool_save_person_info

    r = tool_save_person_info(session, {"name": "Иванов", "position": "Юрист", "interests": "рыбалка"})
    assert r["ok"]
    # повторный вызов дополняет увлечения и не затирает должность
    tool_save_person_info(session, {"name": "Иванов", "interests": "охота"})
    p = session.query(Person).filter(Person.name == "Иванов").one()
    assert p.position == "Юрист"
    assert "рыбалка" in p.interests and "охота" in p.interests


def test_people_crud(client, auth_headers):
    r = client.post(
        "/people",
        json={"name": "Иван", "phone": "+79990001122", "position": "Юрист"},
        headers=auth_headers,
    )
    assert r.status_code == 201
    pid = r.json()["id"]

    r = client.get("/people", headers=auth_headers)
    assert any(x["name"] == "Иван" for x in r.json())

    r = client.patch(f"/people/{pid}", json={"interests": "рыбалка"}, headers=auth_headers)
    assert r.status_code == 200
    assert r.json()["interests"] == "рыбалка"

    r = client.delete(f"/people/{pid}", headers=auth_headers)
    assert r.status_code == 204
