"""한 턴 처리: 기억 불러오기 → 프롬프트 → LLM → 파싱·사전 검증 → (1회 재생성) → 대체 대사."""

from __future__ import annotations

import json
import time
from collections import defaultdict, deque
from pathlib import Path
from typing import Any

from app.content import Content
from app.llm import LLMClient, LLMError, ChatMessage
from app.memory import MemoryKey, MemoryStore
from app.prompt import build_messages
from app.schema import (
    Emotion, Intent, NpcReply, PlayerTone, SessionEndRequest, SessionSummary,
    TurnRequest, TurnResponse, Violation,
)
from app.validate import check_reply, parse_reply

MAX_ATTEMPTS = 2  # 첫 시도 + 위반 사유를 붙인 재생성 1회
HISTORY_TURNS = 6

_REPLY_SCHEMA = NpcReply.model_json_schema()
_SUMMARY_SCHEMA = SessionSummary.model_json_schema()


class NpcBrain:
    def __init__(
        self,
        llm: LLMClient,
        content: Content,
        memory: MemoryStore,
        violation_log: Path | None = None,
    ) -> None:
        self.llm = llm
        self.content = content
        self.memory = memory
        self.violation_log = violation_log
        self._history: dict[str, deque[tuple[str, str]]] = defaultdict(
            lambda: deque(maxlen=HISTORY_TURNS)
        )
        self._fallback_idx = 0

    # ---- 턴 ----
    def handle_turn(self, req: TurnRequest) -> TurnResponse:
        started = time.perf_counter()
        key = MemoryKey(req.world_id, req.npc_id, req.player.uuid)
        memories = self.memory.recall(key, req.utterance)
        history = list(self._history[req.session_id])

        all_violations: list[Violation] = []
        retry_with: list[Violation] | None = None
        reply: NpcReply | None = None
        attempts = 0
        for attempts in range(1, MAX_ATTEMPTS + 1):
            msgs = build_messages(self.content, req, memories, history, retry_with)
            try:
                raw = self.llm.chat_json(msgs, _REPLY_SCHEMA)
            except LLMError as e:
                all_violations.append(Violation(code="LLM_UNAVAILABLE", detail=str(e)[:200]))
                break
            candidate, violations = parse_reply(raw)
            if candidate is not None:
                violations = check_reply(candidate, req)
            if not violations:
                reply = candidate
                break
            all_violations.extend(violations)
            retry_with = violations

        source = "llm"
        if reply is None:
            reply = self._fallback()
            source = "fallback"
        else:
            if reply.memory_note:
                self.memory.add_fact(key, reply.memory_note)
            self._history[req.session_id].append((req.utterance, reply.say))

        resp = TurnResponse(
            reply=reply,
            source=source,
            attempts=attempts,
            violations=all_violations,
            latency_ms=int((time.perf_counter() - started) * 1000),
        )
        self._log(req, resp)
        return resp

    def _fallback(self) -> NpcReply:
        lines = self.content.fallback_lines
        line = lines[self._fallback_idx % len(lines)]
        self._fallback_idx += 1
        return NpcReply(
            say=line, emotion=Emotion.NEUTRAL, intent=Intent.NONE, quest_id=None,
            player_tone=PlayerTone.NEUTRAL, memory_note=None,
        )

    # ---- 대화 종료: 요약 저장 ----
    def end_session(self, req: SessionEndRequest) -> SessionSummary | None:
        history = list(self._history.pop(req.session_id, []))
        if not history and not req.game_events:
            return None
        transcript = "\n".join(f"플레이어: {p}\n{self.content.persona['name']}: {n}" for p, n in history)
        events = "\n".join(f"- {e}" for e in req.game_events) or "- 없음"
        msgs = [
            ChatMessage(
                "system",
                f"너는 NPC {self.content.persona['name']}의 기억을 정리한다. "
                "대화를 NPC 시점의 1~3문장 한국어 요약으로 줄이고, 태그(명사 몇 개), "
                "중요도(1~5), 다음에 기억할 사실(최대 5개)을 JSON으로만 답한다. "
                "대화에 없는 일은 지어내지 않는다.",
            ),
            ChatMessage("user", f"[대화]\n{transcript or '(대화 없음)'}\n\n[게임 사건]\n{events}"),
        ]
        key = MemoryKey(req.world_id, req.npc_id, req.player.uuid)
        try:
            summary = SessionSummary.model_validate_json(self.llm.chat_json(msgs, _SUMMARY_SCHEMA))
        except (LLMError, ValueError):
            return None
        self.memory.add_summary(key, summary.summary, summary.tags, summary.importance)
        for fact in summary.facts:
            self.memory.add_fact(key, fact)
        return summary

    # ---- 기록 (지표의 원천) ----
    def _log(self, req: TurnRequest, resp: TurnResponse) -> None:
        if self.violation_log is None:
            return
        record: dict[str, Any] = {
            "ts": time.time(),
            "model": self.llm.name,
            "world_id": req.world_id,
            "session_id": req.session_id,
            "player_uuid": req.player.uuid,
            "tier": req.relationship.tier.value,
            "utterance": req.utterance,
            "source": resp.source,
            "attempts": resp.attempts,
            "violations": [v.model_dump() for v in resp.violations],
            "reply": resp.reply.model_dump(mode="json"),
            "latency_ms": resp.latency_ms,
        }
        self.violation_log.parent.mkdir(parents=True, exist_ok=True)
        with self.violation_log.open("a", encoding="utf-8") as f:
            f.write(json.dumps(record, ensure_ascii=False) + "\n")
