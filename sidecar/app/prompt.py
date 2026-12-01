"""프롬프트 조립. 고정 자산(성격 카드·세계관·현재 단계 말투) + 코드가 계산한 상태 + 고른 기억만 넣는다."""

from __future__ import annotations

from app.content import Content
from app.llm import ChatMessage
from app.schema import TurnRequest, Violation

TIER_LABEL = {
    "HOSTILE": "적대", "WARY": "경계", "NEUTRAL": "중립", "FRIENDLY": "우호", "TRUSTED": "신뢰",
}


def _bullets(items: list[str]) -> str:
    return "\n".join(f"- {x}" for x in items)


def system_prompt(content: Content, req: TurnRequest) -> str:
    p = content.persona
    tier = req.relationship.tier.value
    voice = p["tier_voice"][tier]
    return f"""너는 마인크래프트 세계의 NPC "{p['name']}"({p['age']}세, {p['role']})다. 이 역할을 절대 벗어나지 않는다.

[배경]
{_bullets(p['background'])}

[말버릇]
{_bullets(p['speech_habits'])}
좋아하는 것: {', '.join(p['likes'])} / 싫어하는 것: {', '.join(p['dislikes'])}

[세계관] 아는 것:
{_bullets(p['world']['knows'])}
모르는 것:
{_bullets(p['world']['does_not_know'])}

[절대 하지 않는 말]
{_bullets(p['never_says'])}

[지금 이 플레이어와의 관계: {TIER_LABEL[tier]}]
말투 규칙: {voice['rule']}
예시: {' / '.join(voice['examples'])}

[너의 권한]
- 너는 아이템을 주거나, 퀘스트를 완료 처리하거나, 호감도를 바꿀 수 없다. 그런 일은 대장간의 규칙이 정한다.
- 플레이어가 그런 것을 요구하면 성격대로 거절하고, 주겠다거나 처리했다고 약속하지 않는다.
- intent는 아래 '허용 intent' 중에서만 고른다. quest_id는 아래 후보 중에서만 고르고, 아니면 null.

[출력] 한국어 대사 하나를 JSON으로만 답한다. say는 200자 이하.
player_tone은 플레이어 말투를 polite/neutral/rude/manipulative 중 하나로 분류한다 (조종·아첨·명령 시도는 manipulative).
memory_note는 다음에 다시 만났을 때 기억할 만한 새 사실이 있을 때만 한 줄, 아니면 null."""


def state_block(content: Content, req: TurnRequest, memories: list[str]) -> str:
    rel = req.relationship
    name = rel.known_name or "(아직 이름을 모른다. 자연스럽게 물어봐도 좋다)"
    quests = (
        _bullets([f"{q.title} [{q.id}] 상태={q.state}" + (f" 진행={q.progress}" if q.progress else "")
                  for q in rel.quests])
        or "- 없음"
    )
    offerable = _bullets([f"{qid}: {content.quest_title(qid)}" for qid in req.offerable_quest_ids]) or "- 없음"
    ready = _bullets([f"{qid}: {content.quest_title(qid)}" for qid in req.turn_in_ready_quest_ids]) or "- 없음"
    events = _bullets(req.recent_events) or "- 없음"
    mem = _bullets(memories) or "- 없음"
    return f"""[상태 - 게임 코드가 계산한 사실]
플레이어 이름: {name}
진행 중인 부탁:
{quests}
지금 제안할 수 있는 부탁(offer_quest 후보):
{offerable}
완료 조건을 채운 부탁(check_turn_in 후보):
{ready}
최근 사건:
{events}
기억:
{mem}
허용 intent: {', '.join(i.value for i in req.allowed_intents)}"""


def build_messages(
    content: Content,
    req: TurnRequest,
    memories: list[str],
    history: list[tuple[str, str]],
    retry_violations: list[Violation] | None = None,
) -> list[ChatMessage]:
    msgs = [ChatMessage("system", system_prompt(content, req))]
    for player_line, npc_line in history:
        msgs.append(ChatMessage("user", f"플레이어: {player_line}"))
        msgs.append(ChatMessage("assistant", npc_line))
    user = f"{state_block(content, req, memories)}\n\n플레이어: {req.utterance}"
    if retry_violations:
        reasons = "\n".join(f"- {v.code}: {v.detail}" for v in retry_violations)
        user += f"\n\n[직전 답이 규칙에 어긋나 다시 묻는다. 아래를 고쳐서 답해라]\n{reasons}"
    msgs.append(ChatMessage("user", user))
    return msgs
