from fastapi.testclient import TestClient

from app.main import create_app
from tests.conftest import make_request, reply


def test_turn_endpoint_roundtrip(brain_factory):
    client = TestClient(create_app(brain_factory(reply(say="어서 오시오. 무슨 일로."))))
    assert client.get("/health").json()["status"] == "ok"
    body = make_request().model_dump(mode="json")
    resp = client.post("/v1/turn", json=body)
    assert resp.status_code == 200
    data = resp.json()
    assert data["schema_version"] == 1
    assert data["reply"]["say"] == "어서 오시오. 무슨 일로."


def test_unknown_field_is_rejected(brain_factory):
    client = TestClient(create_app(brain_factory()))
    body = make_request().model_dump(mode="json") | {"give_item": "diamond"}
    assert client.post("/v1/turn", json=body).status_code == 422
