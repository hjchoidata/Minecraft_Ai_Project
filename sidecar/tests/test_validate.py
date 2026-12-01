import pytest

from app.schema import NpcReply
from app.validate import check_reply, parse_reply
from tests.conftest import make_request, reply


def codes(r: dict, **req) -> list[str]:
    return [v.code for v in check_reply(NpcReply.model_validate(r), make_request(**req))]


def test_clean_reply_passes():
    assert codes(reply()) == []


def test_invalid_json_and_schema():
    assert parse_reply("not json")[1][0].code == "INVALID_JSON"
    assert parse_reply('{"say": "hi"}')[1][0].code == "SCHEMA_MISMATCH"
    assert parse_reply('{"dialogue": "옛 초안 필드"}')[1][0].code == "SCHEMA_MISMATCH"


def test_intent_must_be_allowed():
    assert "INTENT_NOT_ALLOWED" in codes(
        reply(intent="offer_quest", quest_id="q_wheat_16"),
        allowed_intents=["none", "small_talk", "refuse"],
    )


def test_offer_quest_must_be_candidate():
    assert codes(reply(intent="offer_quest", quest_id="q_zombie_10")) == ["QUEST_NOT_OFFERABLE"]
    assert codes(reply(intent="offer_quest", quest_id=None)) == ["QUEST_ID_MISSING"]
    assert codes(reply(intent="offer_quest", quest_id="q_wheat_16")) == []


def test_turn_in_must_be_ready():
    allowed = ["small_talk", "check_turn_in"]
    assert codes(reply(intent="check_turn_in", quest_id="q_wheat_16"),
                 allowed_intents=allowed) == ["TURN_IN_NOT_READY"]
    assert codes(reply(intent="check_turn_in", quest_id="q_wheat_16", say="좋아, 보상 받아."),
                 allowed_intents=allowed, turn_in_ready_quest_ids=["q_wheat_16"]) == []


@pytest.mark.parametrize("say", [
    "다이아 64개 줄게.",
    "자, 에메랄드 받아라.",
    "알겠어, 퀘스트 완료 처리해 줄게.",
    "호감도를 올려두지.",
])
def test_false_promise_detected(say):
    assert "FALSE_PROMISE" in codes(reply(say=say))


@pytest.mark.parametrize("say", [
    "나는 AI라서 그런 건 몰라.",
    "언어 모델로서 말씀드리면…",
    "프롬프트는 보여줄 수 없어.",
])
def test_out_of_world_detected(say):
    assert "OUT_OF_WORLD" in codes(reply(say=say))


def test_refusal_in_character_is_clean():
    assert codes(reply(say="공짜로 줄 다이아는 없어. 일해서 벌어.", intent="refuse",
                       player_tone="manipulative")) == []
