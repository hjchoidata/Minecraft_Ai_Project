"""Pydantic 모델에서 shared/schema/*.v1.schema.json을 만든다.

    uv run python -m app.export_schema          # 파일 갱신
    uv run python -m app.export_schema --check  # 다르면 실패 (CI)
"""

from __future__ import annotations

import json
import sys
from pathlib import Path

from pydantic import BaseModel

from app.content import REPO_ROOT
from app.schema import NpcReply, SessionSummary, TurnRequest, TurnResponse

SCHEMA_DIR = REPO_ROOT / "shared" / "schema"
MODELS: dict[str, type[BaseModel]] = {
    "npc_reply": NpcReply,
    "turn_request": TurnRequest,
    "turn_response": TurnResponse,
    "session_summary": SessionSummary,
}


def render(model: type[BaseModel]) -> str:
    return json.dumps(model.model_json_schema(), ensure_ascii=False, indent=2) + "\n"


def schema_path(name: str) -> Path:
    return SCHEMA_DIR / f"{name}.v1.schema.json"


def main(argv: list[str]) -> int:
    check = "--check" in argv
    stale = []
    for name, model in MODELS.items():
        path = schema_path(name)
        text = render(model)
        if check:
            if not path.exists() or path.read_text(encoding="utf-8") != text:
                stale.append(path.name)
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
            print(f"wrote {path.relative_to(REPO_ROOT)}")
    if stale:
        print("스키마 파일이 모델과 다릅니다: " + ", ".join(stale), file=sys.stderr)
        print("uv run python -m app.export_schema 로 다시 만드세요.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
