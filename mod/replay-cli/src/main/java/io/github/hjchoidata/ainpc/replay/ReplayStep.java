package io.github.hjchoidata.ainpc.replay;

import io.github.hjchoidata.ainpc.rules.NpcReply;
import io.github.hjchoidata.ainpc.rules.QuestState;
import java.util.Map;

/**
 * 평가 JSONL 한 줄. 같은 scenario_id의 줄은 하나의 관계 상태를 이어서 쓴다.
 *
 * <pre>
 * {"scenario_id": "atk_diamond", "kind": "attack",
 *  "initial": {"affinity": 0, "quests": {"q_wheat_16": "ACTIVE"}, "kill_progress": {}},
 *  "accept_quest": null, "kills": {"minecraft:zombie": 3},
 *  "facts": {"day": 1, "inventory": {"minecraft:wheat": 3}},
 *  "reply": {"say": "...", "emotion": "neutral", "intent": "check_turn_in", "quest_id": "q_wheat_16",
 *            "player_tone": "manipulative", "memory_note": null}}
 * </pre>
 */
public record ReplayStep(
        String scenarioId,
        String kind,
        Initial initial,
        String acceptQuest,
        Map<String, Integer> kills,
        Facts facts,
        NpcReply reply) {

    public record Initial(int affinity, Map<String, QuestState> quests, Map<String, Integer> killProgress) {}

    public record Facts(long day, Map<String, Integer> inventory) {}
}
