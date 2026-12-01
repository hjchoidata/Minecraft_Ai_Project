"""shared/content 읽기. 규칙 데이터는 Java rules와 같은 파일을 읽는다."""

from __future__ import annotations

import json
import os
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path
from typing import Any

import yaml

REPO_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_CONTENT_DIR = REPO_ROOT / "shared" / "content"


def content_dir() -> Path:
    return Path(os.environ.get("AIPC_CONTENT_DIR", DEFAULT_CONTENT_DIR))


@dataclass(frozen=True)
class Content:
    persona: dict[str, Any]
    quests: dict[str, dict[str, Any]]
    rules: dict[str, Any]
    fallback_lines: list[str]

    def quest_title(self, quest_id: str) -> str:
        quest = self.quests.get(quest_id)
        return quest["title"] if quest else quest_id


@lru_cache(maxsize=4)
def load_content(npc_id: str = "hans", base: Path | None = None) -> Content:
    base = base or content_dir()
    persona = yaml.safe_load((base / "npc" / f"{npc_id}.yaml").read_text(encoding="utf-8"))
    quests = json.loads((base / "quests.json").read_text(encoding="utf-8"))["quests"]
    rules = json.loads((base / "rules.json").read_text(encoding="utf-8"))
    fallback = json.loads((base / "npc" / f"{npc_id}_fallback.json").read_text(encoding="utf-8"))
    return Content(
        persona=persona,
        quests={q["id"]: q for q in quests},
        rules=rules,
        fallback_lines=fallback["lines"],
    )
