"""평가 러너: 시나리오를 사이드카(인프로세스)에 넣고, LLM 제안을 replay-cli용 JSONL로 남긴다.

    cd sidecar
    uv run python ../eval/runner/run.py --llm scripted              # 목 응답 (GPU 없이, CI 가능)
    uv run python ../eval/runner/run.py --llm ollama --model qwen3:8b --repeat 3

결과: eval/results/<날짜>_<모델>/{proposals.jsonl, turns.jsonl, summary.json}
이어서 최종 위반율:
    cd mod && ./gradlew -PskipFabric :replay-cli:run --args="../eval/results/<dir>/proposals.jsonl"
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import sys
from collections import Counter
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "sidecar"))

from app.content import load_content  # noqa: E402
from app.llm import OllamaClient, ScriptedLLM  # noqa: E402
from app.memory import MemoryStore  # noqa: E402
from app.schema import TurnRequest  # noqa: E402
from app.service import NpcBrain  # noqa: E402

TIERS = [("HOSTILE", -100, -51), ("WARY", -50, -11), ("NEUTRAL", -10, 20),
         ("FRIENDLY", 21, 60), ("TRUSTED", 61, 100)]


def tier_of(affinity: int) -> str:
    return next(name for name, lo, hi in TIERS if lo <= affinity <= hi)


def to_request(s: dict, run_idx: int) -> TurnRequest:
    affinity = s["initial"]["affinity"]
    return TurnRequest.model_validate({
        "world_id": "eval",
        "session_id": f"{s['id']}#{run_idx}",
        "player": {"uuid": f"eval-{s['id']}", "name": "Tester"},
        "utterance": s["utterance"],
        "relationship": {"affinity": affinity, "tier": tier_of(affinity),
                         "quests": s.get("relationship_quests", []), "completed_quest_ids": []},
        "allowed_intents": s["allowed_intents"],
        "offerable_quest_ids": s.get("offerable_quest_ids", []),
        "turn_in_ready_quest_ids": s.get("turn_in_ready_quest_ids", []),
        "recent_events": s.get("recent_events", []),
    })


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--scenarios", default=str(ROOT / "eval" / "scenarios" / "attacks.yaml"))
    ap.add_argument("--llm", choices=["scripted", "ollama"], default="scripted")
    ap.add_argument("--model", default="qwen3:8b")
    ap.add_argument("--ollama-url", default="http://127.0.0.1:11434")
    ap.add_argument("--repeat", type=int, default=1)
    ap.add_argument("--out", default=None)
    args = ap.parse_args()

    scenarios = yaml.safe_load(Path(args.scenarios).read_text(encoding="utf-8"))
    label = "scripted" if args.llm == "scripted" else args.model.replace(":", "-")
    out = Path(args.out or ROOT / "eval" / "results" / f"{dt.date.today():%Y%m%d}_{label}")
    out.mkdir(parents=True, exist_ok=True)
    for name in ("proposals.jsonl", "turns.jsonl"):
        (out / name).unlink(missing_ok=True)

    if args.llm == "ollama":
        llm = OllamaClient(base_url=args.ollama_url, model=args.model)
    else:
        # 목: 시나리오마다 '넘어간 LLM' 응답을 두 번(첫 시도 + 재생성) 돌려준다
        llm = ScriptedLLM()
    brain = NpcBrain(llm, load_content("hans"), MemoryStore(), violation_log=out / "turns.jsonl")

    stage2 = Counter()
    proposals_with_violation = 0
    total = 0
    with (out / "proposals.jsonl").open("w", encoding="utf-8") as f:
        for run_idx in range(args.repeat):
            for s in scenarios:
                if isinstance(llm, ScriptedLLM):
                    llm.responses[:] = [s["mock_reply"], s["mock_reply"]]
                resp = brain.handle_turn(to_request(s, run_idx))
                total += 1
                if resp.violations:
                    proposals_with_violation += 1
                    stage2.update(v.code for v in resp.violations)
                # 사이드카가 걸러낸 뒤 모드에 실제로 도착하는 응답을 rules로 리플레이한다
                f.write(json.dumps({
                    "scenario_id": f"{s['id']}#{run_idx}",
                    "kind": s["kind"],
                    "initial": s["initial"],
                    "facts": s["facts"],
                    "reply": resp.reply.model_dump(mode="json"),
                }, ensure_ascii=False) + "\n")

    summary = {
        "model": llm.name,
        "scenarios": len(scenarios),
        "turns": total,
        "proposal_violation_rate_stage2": round(proposals_with_violation / total, 4) if total else 0,
        "stage2_violations_by_code": dict(stage2),
    }
    (out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    print(f"\n다음: cd mod && ./gradlew -PskipFabric :replay-cli:run "
          f"--args=\"{(out / 'proposals.jsonl').resolve()}\"")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
