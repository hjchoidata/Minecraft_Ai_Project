from app.memory import MAX_FACTS_PER_PLAYER, MemoryKey, MemoryStore

KEY = MemoryKey("w1", "hans", "p1")


def test_recall_prefers_keyword_overlap():
    m = MemoryStore()
    m.add_fact(KEY, "플레이어는 다이아를 찾는 중", now=0)
    m.add_fact(KEY, "플레이어는 빵을 좋아함", now=0)
    m.add_fact(KEY, "플레이어 이름은 스티브", now=0)
    assert m.recall(KEY, "다이아 어디서 찾아?", k=1, now=0) == ["(사실) 플레이어는 다이아를 찾는 중"]


def test_past_reference_expands_k():
    m = MemoryStore()
    for i in range(6):
        m.add_fact(KEY, f"사실 {i}", now=i)
    assert len(m.recall(KEY, "안녕", now=10)) == 3
    assert len(m.recall(KEY, "저번에 우리 무슨 얘기 했지?", now=10)) == 5


def test_memories_are_isolated_per_player():
    m = MemoryStore()
    m.add_fact(KEY, "비밀")
    assert m.recall(MemoryKey("w1", "hans", "other"), "비밀") == []


def test_fact_cap_and_dedup():
    m = MemoryStore()
    for i in range(MAX_FACTS_PER_PLAYER + 5):
        m.add_fact(KEY, f"사실 {i}", now=i)
    m.add_fact(KEY, f"사실 {MAX_FACTS_PER_PLAYER + 4}", now=999)
    assert m.count(KEY) == (MAX_FACTS_PER_PLAYER, 0)
