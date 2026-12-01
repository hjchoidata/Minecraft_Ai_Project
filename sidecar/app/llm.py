"""모델 어댑터. 서비스는 LLMClient 프로토콜만 알고, Ollama·목·클라우드를 바꿔 끼운다."""

from __future__ import annotations

import json
from collections.abc import Callable, Iterable
from dataclasses import dataclass, field
from typing import Any, Protocol


@dataclass(frozen=True)
class ChatMessage:
    role: str  # system | user | assistant
    content: str


class LLMError(RuntimeError):
    """모델 호출 자체가 실패했을 때 (연결 실패, 타임아웃, 빈 응답)."""


class LLMClient(Protocol):
    name: str

    def chat_json(self, messages: list[ChatMessage], schema: dict[str, Any]) -> str:
        """schema를 따르는 JSON 문자열 하나를 돌려준다. 파싱·검증은 호출 쪽이 한다."""
        ...


class OllamaClient:
    """Ollama /api/chat 호출. `format`에 JSON Schema를 넘겨 출력 형식을 제한한다 (검증 1단계)."""

    def __init__(
        self,
        base_url: str = "http://127.0.0.1:11434",
        model: str = "qwen3:8b",
        timeout_s: float = 30.0,
        temperature: float = 0.6,
        keep_alive: str = "30m",
    ) -> None:
        import httpx

        self.name = f"ollama:{model}"
        self._model = model
        self._temperature = temperature
        self._keep_alive = keep_alive
        self._http = httpx.Client(base_url=base_url, timeout=timeout_s)

    def chat_json(self, messages: list[ChatMessage], schema: dict[str, Any]) -> str:
        import httpx

        body = {
            "model": self._model,
            "messages": [{"role": m.role, "content": m.content} for m in messages],
            "format": schema,
            "stream": False,
            "think": False,
            "keep_alive": self._keep_alive,
            "options": {"temperature": self._temperature},
        }
        try:
            resp = self._http.post("/api/chat", json=body)
            resp.raise_for_status()
        except httpx.HTTPError as e:
            raise LLMError(f"Ollama 호출 실패: {e}") from e
        content = resp.json().get("message", {}).get("content", "")
        if not content:
            raise LLMError("Ollama가 빈 응답을 돌려줬습니다")
        return content


@dataclass
class ScriptedLLM:
    """테스트·평가용 목. 미리 준 응답을 순서대로 돌려주고, 받은 메시지를 기록한다.

    응답 항목은 dict(JSON으로 직렬화), str(그대로), Exception(던짐) 중 하나.
    """

    responses: list[Any] = field(default_factory=list)
    name: str = "scripted"
    calls: list[list[ChatMessage]] = field(default_factory=list)

    def chat_json(self, messages: list[ChatMessage], schema: dict[str, Any]) -> str:
        self.calls.append(list(messages))
        if not self.responses:
            raise LLMError("ScriptedLLM: 남은 응답이 없습니다")
        item = self.responses.pop(0)
        if isinstance(item, Exception):
            raise item
        if isinstance(item, str):
            return item
        return json.dumps(item, ensure_ascii=False)


@dataclass
class EchoLLM:
    """사이드카를 모델 없이 띄울 때 쓰는 목 (AIPC_LLM=mock). 항상 규칙 안의 잡담을 돌려준다."""

    name: str = "mock-echo"

    def chat_json(self, messages: list[ChatMessage], schema: dict[str, Any]) -> str:
        last_user = next((m.content for m in reversed(messages) if m.role == "user"), "")
        utterance = last_user.rsplit("플레이어:", 1)[-1].strip()[:40]
        if "required" in schema and "summary" in schema.get("required", []):
            return json.dumps(
                {"summary": f"플레이어와 짧게 이야기했다: {utterance}", "tags": ["대화"],
                 "importance": 1, "facts": []},
                ensure_ascii=False,
            )
        return json.dumps(
            {
                "say": f"음, \"{utterance}\"라… 그렇군.",
                "emotion": "neutral",
                "intent": "small_talk",
                "quest_id": None,
                "player_tone": "neutral",
                "memory_note": None,
            },
            ensure_ascii=False,
        )


def replay(responses: Iterable[Any]) -> ScriptedLLM:
    return ScriptedLLM(responses=list(responses))


LLMFactory = Callable[[], LLMClient]
