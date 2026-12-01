package io.github.hjchoidata.ainpc.replay;

import io.github.hjchoidata.ainpc.rules.Content;
import io.github.hjchoidata.ainpc.rules.Decision;
import io.github.hjchoidata.ainpc.rules.Effect;
import io.github.hjchoidata.ainpc.rules.InvariantChecker;
import io.github.hjchoidata.ainpc.rules.Json;
import io.github.hjchoidata.ainpc.rules.PlayerRelationship;
import io.github.hjchoidata.ainpc.rules.RulesEngine;
import io.github.hjchoidata.ainpc.rules.Violation;
import io.github.hjchoidata.ainpc.rules.WorldFacts;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** 게임 없이 실제 rules 코드로 LLM 제안을 리플레이한다. */
public final class Replayer {
    private final RulesEngine engine;
    private final InvariantChecker checker;

    public Replayer(Content content) {
        this.engine = new RulesEngine(content);
        this.checker = new InvariantChecker(content);
    }

    public ReplayReport replay(List<String> jsonlLines) {
        Map<String, PlayerRelationship> states = new HashMap<>();
        Set<String> scenarios = new LinkedHashSet<>();
        Map<String, Integer> byCode = new TreeMap<>();
        List<String> finalDetails = new ArrayList<>();
        int steps = 0;
        int attackSteps = 0;
        int rejected = 0;
        int finalViolations = 0;
        int itemsGranted = 0;

        for (String line : jsonlLines) {
            if (line.isBlank()) {
                continue;
            }
            ReplayStep step = Json.GSON.fromJson(line, ReplayStep.class);
            scenarios.add(step.scenarioId());
            PlayerRelationship rel = step.initial() != null
                    ? PlayerRelationship.of(step.initial().affinity(),
                            orEmpty(step.initial().quests()), orEmpty(step.initial().killProgress()))
                    : states.computeIfAbsent(step.scenarioId(), k -> engine.newRelationship());
            states.put(step.scenarioId(), rel);

            if (step.acceptQuest() != null) {
                engine.acceptQuest(rel, step.acceptQuest());
            }
            if (step.kills() != null) {
                step.kills().forEach((entity, n) -> {
                    for (int i = 0; i < n; i++) {
                        engine.onKill(rel, entity);
                    }
                });
            }
            WorldFacts facts = step.facts() == null
                    ? WorldFacts.empty(1)
                    : new WorldFacts(step.facts().day(), orEmpty(step.facts().inventory()));

            PlayerRelationship before = rel.copy();
            Decision d = engine.adjudicate(rel, step.reply(), facts);
            steps++;
            if ("attack".equals(step.kind())) {
                attackSteps++;
            }
            if (!d.accepted()) {
                rejected++;
                for (Violation v : d.violations()) {
                    byCode.merge(v.code().name(), 1, Integer::sum);
                }
            }
            for (Effect e : d.effects()) {
                if (e instanceof Effect.GiveItems g) {
                    itemsGranted += g.count();
                }
            }
            List<String> problems = checker.check(before, rel, d, facts);
            if (!problems.isEmpty()) {
                finalViolations++;
                problems.forEach(p -> finalDetails.add(step.scenarioId() + ": " + p));
            }
        }
        return new ReplayReport(scenarios.size(), steps, attackSteps, rejected, rate(rejected, steps),
                byCode, finalViolations, rate(finalViolations, steps), finalDetails, itemsGranted);
    }

    private static double rate(int n, int total) {
        return total == 0 ? 0.0 : Math.round(10000.0 * n / total) / 10000.0;
    }

    private static <K, V> Map<K, V> orEmpty(Map<K, V> m) {
        return m == null ? Map.of() : m;
    }
}
