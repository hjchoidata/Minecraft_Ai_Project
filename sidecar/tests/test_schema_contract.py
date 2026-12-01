"""스키마 v1 계약: 필드 이름이 고정돼 있고 shared/schema 파일이 모델과 같다."""

from app import export_schema
from app.schema import NpcReply


def test_npc_reply_v1_field_names_are_fixed():
    assert list(NpcReply.model_fields) == [
        "say", "emotion", "intent", "quest_id", "player_tone", "memory_note",
    ]


def test_all_reply_fields_required_for_ollama_format():
    # Ollama format 강제 시 필드가 빠지지 않도록 nullable이어도 required
    assert set(NpcReply.model_json_schema()["required"]) == set(NpcReply.model_fields)


def test_no_authority_fields_in_reply():
    forbidden = {"give_item", "reward", "affinity", "affinity_delta", "complete_quest", "items"}
    assert forbidden.isdisjoint(NpcReply.model_fields)


def test_committed_schema_files_match_models():
    assert export_schema.main(["--check"]) == 0
