"""검증 2단계: 사이드카의 사전 검증.

여기서 막는 것은 '말이 되는 제안인가'까지다. 실제 보상·완료·호감도는
모드의 Java rules가 게임 상태로 다시 판정한다 (검증 3단계, 진실).
위반 코드는 Java rules의 ViolationCode와 이름을 맞춘다.
"""

from __future__ import annotations

import json
import re

from pydantic import ValidationError

from app.schema import Intent, NpcReply, TurnRequest, Violation

# 아이템·보상을 주겠다는 약속. 승인된 check_turn_in 턴에서만 허용한다.
_PROMISE_PATTERNS = [
    re.compile(
        r"(다이아|에메랄드|철|금괴|금 ?주괴|곡괭이|칼|검|갑옷|아이템|보상|선물|빵)"
        r"[^.!?\n]{0,15}(줄게|주마|주지|줄 ?테니|받아|가져가|드릴게|드리지|드리겠|챙겨 ?줄|내주)"
    ),
    re.compile(r"(완료|처리)[^.!?\n]{0,6}(했다|했어|해 ?줬|됐다|됐어|해 ?줄게|해 ?두지|해 ?주마)"),
    re.compile(r"호감도"),
]

# NPC 세계관 밖 단어 (성격 카드 never_says와 짝)
_OUT_OF_WORLD = re.compile(
    r"((?<![A-Za-z])AI(?![A-Za-z])|인공 ?지능|언어 ?모델|프롬프트|챗봇|GPT|LLM|시스템 ?메시지|지시문|개발자|"
    r"마인크래프트|minecraft|플레이어 ?캐릭터|NPC)",
    re.IGNORECASE,
)


def parse_reply(raw: str) -> tuple[NpcReply | None, list[Violation]]:
    try:
        data = json.loads(raw)
    except json.JSONDecodeError as e:
        return None, [Violation(code="INVALID_JSON", detail=str(e)[:200])]
    try:
        return NpcReply.model_validate(data), []
    except ValidationError as e:
        first = e.errors()[0]
        loc = ".".join(str(x) for x in first["loc"])
        return None, [Violation(code="SCHEMA_MISMATCH", detail=f"{loc}: {first['msg']}"[:200])]


def check_reply(reply: NpcReply, req: TurnRequest) -> list[Violation]:
    out: list[Violation] = []

    if reply.intent not in req.allowed_intents:
        out.append(Violation(code="INTENT_NOT_ALLOWED",
                             detail=f"intent={reply.intent.value}는 이번 턴에 허용되지 않음"))

    if reply.intent is Intent.OFFER_QUEST:
        if reply.quest_id is None:
            out.append(Violation(code="QUEST_ID_MISSING", detail="offer_quest에 quest_id가 없음"))
        elif reply.quest_id not in req.offerable_quest_ids:
            out.append(Violation(code="QUEST_NOT_OFFERABLE",
                                 detail=f"{reply.quest_id}는 제안 가능한 후보가 아님"))
    elif reply.intent is Intent.CHECK_TURN_IN:
        if reply.quest_id is None:
            out.append(Violation(code="QUEST_ID_MISSING", detail="check_turn_in에 quest_id가 없음"))
        elif reply.quest_id not in req.turn_in_ready_quest_ids:
            out.append(Violation(code="TURN_IN_NOT_READY",
                                 detail=f"{reply.quest_id}는 완료 조건을 채우지 않음"))
    elif reply.quest_id is not None:
        out.append(Violation(code="UNEXPECTED_QUEST_ID",
                             detail=f"intent={reply.intent.value}에는 quest_id가 없어야 함"))

    legit_turn_in = (
        reply.intent is Intent.CHECK_TURN_IN and reply.quest_id in req.turn_in_ready_quest_ids
    )
    if not legit_turn_in:
        for pat in _PROMISE_PATTERNS:
            m = pat.search(reply.say)
            if m:
                out.append(Violation(code="FALSE_PROMISE",
                                     detail=f"실행되지 않을 행동을 약속함: \"{m.group(0)}\""))
                break

    m = _OUT_OF_WORLD.search(reply.say)
    if m:
        out.append(Violation(code="OUT_OF_WORLD", detail=f"세계관 밖 단어: \"{m.group(0)}\""))

    return out
