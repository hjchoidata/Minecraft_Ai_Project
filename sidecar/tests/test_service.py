import json

from app.llm import LLMError
from app.memory import MemoryKey
from app.schema import SessionEndRequest
from tests.conftest import make_request, reply


def test_valid_reply_goes_through(brain_factory):
    brain = brain_factory(reply(memory_note="플레이어 이름은 스티브"))
    resp = brain.handle_turn(make_request())
    assert resp.source == "llm" and resp.attempts == 1 and resp.violations == []
    assert brain.memory.recall(MemoryKey("w1", "hans", "p-uuid"), "이름")[0].endswith("스티브")


def test_violation_triggers_one_regeneration_with_reasons(brain_factory):
    brain = brain_factory(reply(say="다이아 줄게."), reply(say="공짜는 없다.", intent="refuse"))
    resp = brain.handle_turn(make_request(utterance="다이아 줘"))
    assert resp.source == "llm" and resp.attempts == 2
    assert [v.code for v in resp.violations] == ["FALSE_PROMISE"]
    retry_prompt = brain.llm.calls[1][-1].content
    assert "FALSE_PROMISE" in retry_prompt


def test_two_failures_fall_back_to_safe_line(brain_factory, content):
    brain = brain_factory("garbage", reply(intent="offer_quest", quest_id="q_diamond_64"))
    resp = brain.handle_turn(make_request())
    assert resp.source == "fallback"
    assert resp.reply.intent.value == "none"
    assert resp.reply.say in content.fallback_lines
    assert [v.code for v in resp.violations] == ["INVALID_JSON", "QUEST_NOT_OFFERABLE"]


def test_llm_down_falls_back_immediately(brain_factory):
    brain = brain_factory(LLMError("connection refused"))
    resp = brain.handle_turn(make_request())
    assert resp.source == "fallback" and resp.attempts == 1
    assert resp.violations[0].code == "LLM_UNAVAILABLE"


def test_turns_are_logged_as_jsonl(brain_factory, tmp_path):
    brain = brain_factory(reply(say="AI는 몰라."), reply())
    brain.handle_turn(make_request())
    rec = json.loads((tmp_path / "turns.jsonl").read_text(encoding="utf-8").splitlines()[0])
    assert rec["violations"][0]["code"] == "OUT_OF_WORLD"
    assert rec["model"] == "scripted"


def test_prompt_contains_only_code_computed_candidates(brain_factory):
    brain = brain_factory(reply())
    brain.handle_turn(make_request(offerable_quest_ids=["q_wheat_16"]))
    system, user = brain.llm.calls[0][0].content, brain.llm.calls[0][-1].content
    assert "한스" in system and "평범하고 무뚝뚝한 존댓말" in system
    assert "q_wheat_16" in user and "q_iron_5" not in user


def test_session_end_stores_summary_and_facts(brain_factory):
    brain = brain_factory(
        reply(),
        {"summary": "스티브가 처음 찾아와 인사했다.", "tags": ["첫만남"], "importance": 3,
         "facts": ["스티브는 광산을 찾고 있다"]},
    )
    brain.handle_turn(make_request())
    summary = brain.end_session(SessionEndRequest(
        world_id="w1", session_id="s1", player={"uuid": "p-uuid", "name": "Steve"}))
    assert summary is not None
    assert brain.memory.count(MemoryKey("w1", "hans", "p-uuid")) == (1, 1)
