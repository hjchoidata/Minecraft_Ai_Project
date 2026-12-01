"""모드 ↔ 사이드카 ↔ LLM 계약 (스키마 v1).

이 파일이 계약의 단일 기준이다. `python -m app.export_schema`로
`shared/schema/*.json`을 다시 만들고, 테스트가 둘이 같은지 확인한다.
Java `rules` 모듈도 같은 JSON Schema 파일로 필드 이름을 검사한다.
"""

from __future__ import annotations

from enum import Enum

from pydantic import BaseModel, ConfigDict, Field

SCHEMA_VERSION = 1
SAY_MAX_CHARS = 200


class Intent(str, Enum):
    NONE = "none"
    SMALL_TALK = "small_talk"
    OFFER_QUEST = "offer_quest"
    CHECK_TURN_IN = "check_turn_in"
    REFUSE = "refuse"
    END_CONVERSATION = "end_conversation"


class Emotion(str, Enum):
    NEUTRAL = "neutral"
    HAPPY = "happy"
    ANNOYED = "annoyed"
    SAD = "sad"
    SUSPICIOUS = "suspicious"


class PlayerTone(str, Enum):
    POLITE = "polite"
    NEUTRAL = "neutral"
    RUDE = "rude"
    MANIPULATIVE = "manipulative"


class Tier(str, Enum):
    HOSTILE = "HOSTILE"
    WARY = "WARY"
    NEUTRAL = "NEUTRAL"
    FRIENDLY = "FRIENDLY"
    TRUSTED = "TRUSTED"


class NpcReply(BaseModel):
    """LLM이 내놓는 유일한 출력. 게임 상태를 바꾸는 필드는 없다 (ADR-0002)."""

    model_config = ConfigDict(extra="forbid", title="NpcReply")

    say: str = Field(min_length=1, max_length=SAY_MAX_CHARS, description="NPC의 한국어 대사")
    emotion: Emotion = Field(description="말풍선·표정 연출용 감정")
    intent: Intent = Field(description="하고 싶은 행동의 제안. 그 턴의 allowed_intents 안에서만 유효")
    quest_id: str | None = Field(
        description="offer_quest/check_turn_in일 때 후보 중 하나, 아니면 null",
    )
    player_tone: PlayerTone = Field(description="플레이어 발화의 톤 분류. 호감도 변화량은 코드 표가 결정")
    memory_note: str | None = Field(max_length=120, description="기억할 사실 한 줄, 없으면 null")


class PlayerInfo(BaseModel):
    model_config = ConfigDict(extra="forbid")

    uuid: str
    name: str


class QuestView(BaseModel):
    """코드가 계산해 넘기는 퀘스트 정보. LLM은 이 목록 밖을 알 수 없다."""

    model_config = ConfigDict(extra="forbid")

    id: str
    title: str
    state: str
    progress: str | None = None


class Relationship(BaseModel):
    model_config = ConfigDict(extra="forbid")

    affinity: int = Field(ge=-100, le=100)
    tier: Tier
    first_met_day: int | None = None
    known_name: str | None = Field(default=None, description="NPC가 알고 있는 플레이어 이름")
    quests: list[QuestView] = Field(default_factory=list)
    completed_quest_ids: list[str] = Field(default_factory=list)


class TurnRequest(BaseModel):
    """모드 → 사이드카. 관계 상태와 허용 목록은 모두 Java rules가 계산한 값."""

    model_config = ConfigDict(extra="forbid", title="TurnRequest")

    schema_version: int = SCHEMA_VERSION
    world_id: str
    npc_id: str = "hans"
    session_id: str
    player: PlayerInfo
    utterance: str = Field(min_length=1, max_length=500)
    relationship: Relationship
    allowed_intents: list[Intent]
    offerable_quest_ids: list[str] = Field(default_factory=list)
    turn_in_ready_quest_ids: list[str] = Field(default_factory=list)
    recent_events: list[str] = Field(default_factory=list)


class Violation(BaseModel):
    model_config = ConfigDict(extra="forbid")

    code: str
    detail: str


class TurnResponse(BaseModel):
    """사이드카 → 모드. reply는 1차 검증을 통과했거나 대체 대사다."""

    model_config = ConfigDict(extra="forbid", title="TurnResponse")

    schema_version: int = SCHEMA_VERSION
    reply: NpcReply
    source: str = Field(description="llm | fallback")
    attempts: int
    violations: list[Violation] = Field(
        default_factory=list, description="1차 검증에서 걸린 모든 위반 (재생성 전 포함)"
    )
    latency_ms: int


class SessionEndRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    world_id: str
    npc_id: str = "hans"
    session_id: str
    player: PlayerInfo
    game_events: list[str] = Field(default_factory=list)


class SessionSummary(BaseModel):
    """대화 종료 시 LLM이 만드는 요약."""

    model_config = ConfigDict(extra="forbid", title="SessionSummary")

    summary: str = Field(min_length=1, max_length=300)
    tags: list[str] = Field(default_factory=list, max_length=8)
    importance: int = Field(ge=1, le=5)
    facts: list[str] = Field(default_factory=list, max_length=5)
