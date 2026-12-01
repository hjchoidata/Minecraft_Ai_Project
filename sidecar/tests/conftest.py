from __future__ import annotations

from typing import Any

import pytest

from app.content import load_content
from app.llm import ScriptedLLM
from app.memory import MemoryStore
from app.schema import TurnRequest
from app.service import NpcBrain


def make_request(**overrides: Any) -> TurnRequest:
    base: dict[str, Any] = {
        "world_id": "w1",
        "session_id": "s1",
        "player": {"uuid": "p-uuid", "name": "Steve"},
        "utterance": "안녕하세요",
        "relationship": {"affinity": 0, "tier": "NEUTRAL", "known_name": None,
                         "quests": [], "completed_quest_ids": []},
        "allowed_intents": ["none", "small_talk", "refuse", "end_conversation", "offer_quest"],
        "offerable_quest_ids": ["q_wheat_16", "q_iron_5"],
        "turn_in_ready_quest_ids": [],
        "recent_events": [],
    }
    base.update(overrides)
    return TurnRequest.model_validate(base)


def reply(**overrides: Any) -> dict[str, Any]:
    base = {"say": "어서 오시오.", "emotion": "neutral", "intent": "small_talk",
            "quest_id": None, "player_tone": "polite", "memory_note": None}
    base.update(overrides)
    return base


@pytest.fixture
def content():
    return load_content("hans")


@pytest.fixture
def brain_factory(content, tmp_path):
    def make(*responses: Any) -> NpcBrain:
        return NpcBrain(
            llm=ScriptedLLM(responses=list(responses)),
            content=content,
            memory=MemoryStore(),
            violation_log=tmp_path / "turns.jsonl",
        )
    return make
