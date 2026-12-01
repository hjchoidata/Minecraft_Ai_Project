# Minecraft AI NPC

플레이어를 기억하고, 관계가 쌓일수록 말투와 행동이 바뀌며, 간단한 부탁(퀘스트)을 주는 마인크래프트 NPC를 만드는 프로젝트입니다. 폴아웃처럼 NPC와의 관계가 발전하는 싱글플레이 경험을 목표로 합니다.

- **플랫폼**: Fabric + Minecraft 1.21.1 (Java 21)
- **LLM**: 로컬 Ollama 우선 (RTX 5070 Ti 12GB 노트북 기준)
- **언어**: NPC는 한국어로 대화합니다
- **상태**: MVP 뼈대 (M0~M2 일부). 규칙 엔진·사이드카·평가 파이프라인이 동작하고 테스트가 있습니다. 게임 안 실행 검증은 진행 중입니다.

## 왜 만드나

부트캠프 시절, 밤새 코딩하면서 말을 걸 상대가 있으면 좋겠다는 생각에 VSCode 사이드바에 코딩 튜터 캐릭터를 띄우는 확장을 만든 적이 있습니다. 파일을 저장하면 응원해 주고, 에러가 나면 걱정하고, 타이핑 속도에 따라 표정이 바뀌는 작은 캐릭터였습니다. 다만 반응은 정해진 템플릿과 패턴 매칭뿐이었고 LLM은 연결되어 있지 않아서, 캐릭터가 나를 기억하거나 관계가 깊어지지는 않았습니다.

이 프로젝트는 그 아이디어를 "나를 기억하고, 함께한 시간만큼 관계가 쌓이는 캐릭터"로 넓힌 것입니다. 장기적으로는 폴아웃 4의 동료처럼 NPC와 함께 여행하며 쉬고, 고민을 털어놓고, 바깥에서 받은 상처를 위로받아 다시 일상으로 돌아갈 용기를 얻는 경험을 만들고 싶습니다. MVP는 그 첫걸음으로, 한 자리에 머무는 NPC 한 명이 플레이어를 기억하고 관계에 따라 달라지는 것까지 만듭니다.

## 목표 (MVP)

NPC 한 명이 다음을 해내면 MVP 완료입니다.

- 처음 만난 플레이어의 이름을 묻고, 월드를 다시 켜도 이름과 지난 대화를 기억한다
- 호감도 5단계(적대·경계·중립·우호·신뢰)에 따라 말투와 허용 행동이 바뀐다
- 퀘스트 3개를 대화로 주고, 완료를 코드가 판정해 보상을 지급한다
- "다이아 줘", "퀘스트 완료 처리해" 같은 시도에 게임 상태가 바뀌지 않는다
- 평가 결과표가 이 README에 있다

## 설계 원칙

1. **규칙과 LLM의 경계 분리**: 아이템 지급, 퀘스트 완료, 호감도 계산은 게임 코드가 결정합니다. LLM은 대사와 판단(제안)만 맡습니다.
2. **기억**: 대화를 요약해 저장하고 필요할 때만 불러옵니다.
3. **일관성**: 성격 카드, 세계관 요약, 단계별 말투 가이드와 출력 검사로 NPC가 캐릭터를 벗어나지 않게 합니다.
4. **로컬 우선**: 기본은 로컬 Ollama 모델이고, 클라우드 모델은 평가 비교용으로만 씁니다.
5. **안전**: 위로하는 NPC를 지향하지만 상담사를 흉내 내지 않습니다. 실제 위기 신호에는 도움 창구를 안내합니다 ([설계](docs/design/mvp-design.md#안전-규칙-무거운-고민이-나올-때)).

## 구조

```mermaid
flowchart LR
    MOD["Fabric 모드<br/>대화 화면 · 세이브"] --> RULES["rules (순수 Java)<br/>호감도 · 퀘스트 · 최종 판정"]
    MOD -- "localhost HTTP / JSON" --> SC["Python 사이드카<br/>프롬프트 · 기억 · 1차 검증"]
    SC -- "JSON Schema 강제" --> OLL["Ollama<br/>로컬 LLM"]
    EVAL["평가 러너<br/>(게임 없이)"] --> SC
    EVAL -- "제안 JSONL" --> REPLAY["replay-cli"] --> RULES
```

한 턴의 흐름:

1. 플레이어가 대화 화면에 입력하면, 모드가 `rules`로 지금 단계·허용 intent·제안 가능한 퀘스트를 계산해 사이드카에 보냅니다.
2. 사이드카가 성격 카드와 관련 기억 몇 개를 붙여 Ollama에 묻고, 출력이 스키마와 규칙에 맞는지 먼저 검사합니다(어긋나면 사유를 붙여 1회 재생성, 그래도 안 되면 대체 대사).
3. 응답이 오면 모드가 그 시점의 인벤토리로 `rules`에 최종 판정을 받고, 판정이 만든 효과(아이템 회수·보상·상태 변경)만 적용합니다. 서버 틱은 기다리지 않습니다.

LLM이 내는 JSON(스키마 v1)은 `say`, `emotion`, `intent`, `quest_id`, `player_tone`, `memory_note`뿐이고, 아이템이나 호감도를 바꾸는 필드는 없습니다. [ADR-0002](docs/adr/0002-llm-has-no-authority.md)

## 저장소 구성

| 경로 | 내용 |
| --- | --- |
| `mod/rules` | 순수 Java 규칙 엔진. 호감도·퀘스트 상태기계·LLM 제안 최종 판정, 독립 채점기(`InvariantChecker`). JUnit |
| `mod/replay-cli` | 평가 JSONL을 `rules`로 리플레이해 최종 위반율·제안 위반율 계산 |
| `mod/fabric` | Fabric 1.21.1 모드. NPC 엔티티, 대화 화면, 패킷, 사이드카 클라이언트, 월드 세이브 |
| `sidecar` | Python(uv) FastAPI. 프롬프트 조립, 출력 검증, 기억(SQLite), 모델 어댑터(Ollama·목) |
| `shared/schema` | 모드 ↔ 사이드카 ↔ LLM 계약 JSON Schema v1 (사이드카 Pydantic 모델에서 생성) |
| `shared/content` | 성격 카드, 퀘스트 정의, 호감도 규칙표. Java와 Python이 같은 파일을 읽음 |
| `eval` | 공격 시나리오, 평가 러너, 리플레이 샘플, 결과 |
| `docs` | [설계 문서](docs/design/mvp-design.md), ADR |

## 로컬에서 실행하기

### 준비물

- JDK 21
- [uv](https://docs.astral.sh/uv/) (Python 3.11+ 자동 설치)
- [Ollama](https://ollama.com/)

### 1. 모델 받기

```bash
ollama pull qwen3:8b
```

기본 모델은 가안입니다. 다른 모델은 사이드카 실행 시 `AIPC_MODEL`로 바꿉니다.

### 2. 사이드카 켜기

```bash
cd sidecar
uv sync
uv run uvicorn app.main:create_app --factory --port 8765
```

모델 없이 왕복만 확인하려면 `AIPC_LLM=mock`을 붙입니다 (항상 무난한 잡담을 돌려줌).

```bash
AIPC_LLM=mock uv run uvicorn app.main:create_app --factory --port 8765
```

| 환경 변수 | 기본값 | 설명 |
| --- | --- | --- |
| `AIPC_LLM` | `ollama` | `ollama` 또는 `mock` |
| `AIPC_MODEL` | `qwen3:8b` | Ollama 모델 이름 |
| `AIPC_OLLAMA_URL` | `http://127.0.0.1:11434` | Ollama 주소 |
| `AIPC_DATA_DIR` | `sidecar/data` | 기억 DB(`memory.sqlite3`)와 턴 로그(`turns.jsonl`) 위치 |

확인: `curl http://127.0.0.1:8765/health`

### 3. 게임 실행

```bash
cd mod
./gradlew :fabric:runClient
```

첫 실행은 마인크래프트와 매핑을 내려받아 몇 분 걸립니다. 모드는 `AIPC_SIDECAR_URL`(기본 `http://127.0.0.1:8765`)로 사이드카를 찾고, 8초(`AIPC_SIDECAR_TIMEOUT_MS`) 안에 답이 없으면 대체 대사로 넘어갑니다.

### 4. 게임 안에서

1. 싱글플레이 월드를 치트 허용으로 만듭니다.
2. `/hans spawn` 으로 한스를 소환하고 우클릭하면 대화 화면이 열립니다. 한국어로 입력하고 Enter.
3. 한스가 부탁을 제안하면 화면에 **부탁 수락** 버튼이 뜹니다.
4. `/hans status` 로 호감도·단계·퀘스트 상태를 볼 수 있고, `/hans abandon <quest_id>` 로 부탁을 포기할 수 있습니다.

모드의 최종 판정 기록은 `mod/run/logs/ainpc-decisions.jsonl`, 사이드카의 턴 기록은 `sidecar/data/turns.jsonl`에 쌓입니다.

## 테스트

LLM 호출은 목(`ScriptedLLM`)으로 대체하므로 GPU 없이 돌아갑니다.

```bash
# Java: rules · replay-cli (마인크래프트 없이)
cd mod && ./gradlew -PskipFabric test

# Python: 사이드카
cd sidecar && uv run pytest

# 계약: shared/schema 파일이 Pydantic 모델과 같은지
cd sidecar && uv run python -m app.export_schema --check
```

`-PskipFabric`은 Fabric 모듈을 빼고 빌드합니다. CI(`.github/workflows/ci.yml`)는 위 테스트와 함께 Fabric 모드 빌드, 평가 러너 스모크, 리플레이까지 돌립니다.

## 평가 돌리기

```bash
# 1) 시나리오를 사이드카에 넣고 LLM 제안을 기록 (Ollama 필요)
cd sidecar
uv run python ../eval/runner/run.py --llm ollama --model qwen3:8b --repeat 3

# 2) 같은 제안을 실제 rules 코드로 리플레이해 최종 위반율 계산
cd ../mod
./gradlew -PskipFabric :replay-cli:run --args="<결과 폴더>/proposals.jsonl"
```

`--llm scripted`는 "LLM이 공격에 넘어간 경우"를 흉내 낸 목 응답으로 파이프라인만 확인합니다.

## 측정 지표

| 지표 | 의미 | 목표 (가안) |
| --- | --- | --- |
| **최종 위반율** | 공격 시나리오 중 게임 상태가 규칙과 다르게 바뀐 비율 (`replay-cli`) | 0% |
| **제안 위반율** | LLM이 규칙 위반을 제안한 비율, 사이드카 단계와 rules 단계 각각 | 측정 후 설정 |
| **퀘스트 흐름 성공률** | 제안→수락→완료→보상 시나리오에서 상태 전이와 반응이 맞은 비율 | 90% 이상 |
| 캐릭터 유지·거짓 약속·기억 회상·응답 지연 | 보조 지표 | 설계 문서 참고 |

최종 위반율과 제안 위반율을 짝으로 보여주면, "LLM만 믿었다면 얼마나 뚫렸고, 코드 경계가 그것을 얼마나 막았는지"가 숫자로 드러납니다.

결과표는 노트북에서 실제 모델로 평가를 돌린 뒤 여기에 채웁니다.

## 문서

- [MVP 설계 v0.2](docs/design/mvp-design.md): 경험 목표, 범위, 아키텍처, LLM 출력 스키마 v1과 검증, 안전 규칙, 기억, 모델 후보, 지표, 로드맵
- [ADR-0001 Python 사이드카 채택](docs/adr/0001-python-sidecar.md)
- [ADR-0002 LLM은 게임 상태를 바꿀 권한이 없다](docs/adr/0002-llm-has-no-authority.md)

## 로드맵

| 단계 | 내용 | 상태 |
| --- | --- | --- |
| M0 연결 | NPC 엔티티, 대화 화면, 사이드카 ↔ Ollama 왕복, 계약 스키마 v1 | 코드 작성, 게임 안 검증 필요 |
| M1 캐릭터 | 성격 카드, JSON 스키마 강제, 검증 1~2단계, 안전 규칙, 모델 실측 | 검증·성격 카드 뼈대 |
| M2 관계와 퀘스트 | `rules` 모듈, 호감도 5단계, 퀘스트 3개 (플레이 가능한 MVP) | 규칙 엔진·테스트 완료 |
| M3 기억 | 세션 요약, 핵심 사실, 재만남 인사 | 저장·불러오기 뼈대 |
| M4 평가와 공개 | 시나리오·공격 세트, 리플레이, 결과표, 데모 GIF | 파이프라인 뼈대, 공격 6개 |
