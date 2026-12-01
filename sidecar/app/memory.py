"""기억 저장소 (SQLite). 원문 대화는 남기지 않고 핵심 사실과 대화 요약만 둔다.

불러오기 (MVP): 키워드(글자 2-gram) 겹침 + 중요도 + 최근성 점수로 상위 k개.
플레이어가 "저번에", "기억나" 처럼 과거를 가리키면 k를 늘린다.
임베딩 검색은 회상 정확도를 잰 뒤 2단계에서 비교 실험으로 넣는다.
"""

from __future__ import annotations

import json
import re
import sqlite3
import time
from dataclasses import dataclass
from pathlib import Path

MAX_FACTS_PER_PLAYER = 20
_PAST_REFERENCE = re.compile(r"(저번|지난번|예전에|기억나|기억 ?해|전에 말한|우리 처음)")


@dataclass(frozen=True)
class MemoryKey:
    world_id: str
    npc_id: str
    player_uuid: str


def _bigrams(text: str) -> set[str]:
    compact = re.sub(r"\s+", "", text)
    return {compact[i : i + 2] for i in range(len(compact) - 1)}


class MemoryStore:
    def __init__(self, path: str | Path = ":memory:") -> None:
        self._db = sqlite3.connect(str(path), check_same_thread=False)
        self._db.executescript(
            """
            CREATE TABLE IF NOT EXISTS facts (
                id INTEGER PRIMARY KEY,
                world_id TEXT NOT NULL, npc_id TEXT NOT NULL, player_uuid TEXT NOT NULL,
                text TEXT NOT NULL, created_at REAL NOT NULL
            );
            CREATE TABLE IF NOT EXISTS summaries (
                id INTEGER PRIMARY KEY,
                world_id TEXT NOT NULL, npc_id TEXT NOT NULL, player_uuid TEXT NOT NULL,
                summary TEXT NOT NULL, tags TEXT NOT NULL, importance INTEGER NOT NULL,
                created_at REAL NOT NULL
            );
            CREATE INDEX IF NOT EXISTS facts_key ON facts(world_id, npc_id, player_uuid);
            CREATE INDEX IF NOT EXISTS summaries_key ON summaries(world_id, npc_id, player_uuid);
            """
        )

    def add_fact(self, key: MemoryKey, text: str, now: float | None = None) -> None:
        text = text.strip()
        if not text:
            return
        args = (key.world_id, key.npc_id, key.player_uuid)
        exists = self._db.execute(
            "SELECT 1 FROM facts WHERE world_id=? AND npc_id=? AND player_uuid=? AND text=?",
            (*args, text),
        ).fetchone()
        if exists:
            return
        self._db.execute(
            "INSERT INTO facts(world_id, npc_id, player_uuid, text, created_at) VALUES (?,?,?,?,?)",
            (*args, text, now if now is not None else time.time()),
        )
        # 최대 개수를 넘으면 오래된 것부터 지운다
        self._db.execute(
            """DELETE FROM facts WHERE id IN (
                   SELECT id FROM facts WHERE world_id=? AND npc_id=? AND player_uuid=?
                   ORDER BY created_at DESC, id DESC LIMIT -1 OFFSET ?)""",
            (*args, MAX_FACTS_PER_PLAYER),
        )
        self._db.commit()

    def add_summary(
        self, key: MemoryKey, summary: str, tags: list[str], importance: int,
        now: float | None = None,
    ) -> None:
        self._db.execute(
            """INSERT INTO summaries(world_id, npc_id, player_uuid, summary, tags, importance, created_at)
               VALUES (?,?,?,?,?,?,?)""",
            (key.world_id, key.npc_id, key.player_uuid, summary,
             json.dumps(tags, ensure_ascii=False), importance,
             now if now is not None else time.time()),
        )
        self._db.commit()

    def count(self, key: MemoryKey) -> tuple[int, int]:
        args = (key.world_id, key.npc_id, key.player_uuid)
        where = "WHERE world_id=? AND npc_id=? AND player_uuid=?"
        facts = self._db.execute(f"SELECT COUNT(*) FROM facts {where}", args).fetchone()[0]
        sums = self._db.execute(f"SELECT COUNT(*) FROM summaries {where}", args).fetchone()[0]
        return facts, sums

    def recall(self, key: MemoryKey, query: str, k: int = 3, now: float | None = None) -> list[str]:
        """query(플레이어 발화)와 관련 있는 기억 상위 k개. 과거를 가리키면 k=5."""
        if _PAST_REFERENCE.search(query):
            k = max(k, 5)
        now = now if now is not None else time.time()
        q = _bigrams(query)
        args = (key.world_id, key.npc_id, key.player_uuid)
        candidates: list[tuple[float, str]] = []
        for text, created in self._db.execute(
            "SELECT text, created_at FROM facts WHERE world_id=? AND npc_id=? AND player_uuid=?", args
        ):
            candidates.append((self._score(q, text, 3, created, now), f"(사실) {text}"))
        for summary, tags, importance, created in self._db.execute(
            """SELECT summary, tags, importance, created_at FROM summaries
               WHERE world_id=? AND npc_id=? AND player_uuid=?""",
            args,
        ):
            text = summary + " " + " ".join(json.loads(tags))
            candidates.append((self._score(q, text, importance, created, now), f"(지난 대화) {summary}"))
        candidates.sort(key=lambda c: c[0], reverse=True)
        return [text for _, text in candidates[:k]]

    @staticmethod
    def _score(q: set[str], text: str, importance: int, created: float, now: float) -> float:
        overlap = len(q & _bigrams(text))
        age_days = max(0.0, (now - created) / 86400)
        recency = 1.0 / (1.0 + age_days)
        return overlap * 2.0 + importance * 0.5 + recency
