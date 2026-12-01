"""FastAPI 진입점.

    uv run uvicorn app.main:create_app --factory --port 8765                # Ollama 사용
    AIPC_LLM=mock uv run uvicorn app.main:create_app --factory --port 8765  # 모델 없이 왕복만 확인

환경 변수
    AIPC_LLM          ollama(기본) | mock
    AIPC_OLLAMA_URL   기본 http://127.0.0.1:11434
    AIPC_MODEL        기본 qwen3:8b
    AIPC_DATA_DIR     기억 DB·로그 위치, 기본 sidecar/data
"""

from __future__ import annotations

import os
from pathlib import Path

from fastapi import FastAPI

from app.content import load_content
from app.llm import EchoLLM, LLMClient, OllamaClient
from app.memory import MemoryStore
from app.schema import SessionEndRequest, SessionSummary, TurnRequest, TurnResponse
from app.service import NpcBrain


def make_llm() -> LLMClient:
    if os.environ.get("AIPC_LLM", "ollama") == "mock":
        return EchoLLM()
    return OllamaClient(
        base_url=os.environ.get("AIPC_OLLAMA_URL", "http://127.0.0.1:11434"),
        model=os.environ.get("AIPC_MODEL", "qwen3:8b"),
    )


def create_app(brain: NpcBrain | None = None) -> FastAPI:
    if brain is None:
        data_dir = Path(os.environ.get("AIPC_DATA_DIR", Path(__file__).resolve().parents[1] / "data"))
        data_dir.mkdir(parents=True, exist_ok=True)
        brain = NpcBrain(
            llm=make_llm(),
            content=load_content("hans"),
            memory=MemoryStore(data_dir / "memory.sqlite3"),
            violation_log=data_dir / "turns.jsonl",
        )

    app = FastAPI(title="AI NPC sidecar", version="0.1.0")
    app.state.brain = brain

    @app.get("/health")
    def health() -> dict[str, str]:
        return {"status": "ok", "model": brain.llm.name}

    @app.post("/v1/turn", response_model=TurnResponse)
    def turn(req: TurnRequest) -> TurnResponse:
        return brain.handle_turn(req)

    @app.post("/v1/session/end", response_model=SessionSummary | None)
    def session_end(req: SessionEndRequest) -> SessionSummary | None:
        return brain.end_session(req)

    return app

