package io.github.hjchoidata.ainpc;

import io.github.hjchoidata.ainpc.dialogue.DialogueService;
import io.github.hjchoidata.ainpc.dialogue.SidecarClient;
import io.github.hjchoidata.ainpc.entity.ModEntities;
import io.github.hjchoidata.ainpc.net.ModPayloads;
import io.github.hjchoidata.ainpc.rules.Content;
import io.github.hjchoidata.ainpc.rules.RulesEngine;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AiNpcMod implements ModInitializer {
    public static final String MOD_ID = "ainpc";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    private static DialogueService dialogue;

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    public static DialogueService dialogue() {
        return dialogue;
    }

    @Override
    public void onInitialize() {
        RulesEngine engine = new RulesEngine(Content.fromClasspath());
        SidecarClient sidecar = SidecarClient.fromEnvironment();
        dialogue = new DialogueService(engine, sidecar);

        ModEntities.register();
        ModPayloads.registerServer(dialogue);
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, registryAccess, environment) -> HansCommand.register(dispatcher, dialogue));
        ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((world, killer, killed) -> {
            if (killer instanceof ServerPlayerEntity player) {
                dialogue.onKill(player, killed);
            }
        });

        LOG.info("AI NPC 초기화 완료. 사이드카: {}", sidecar.baseUrl());
    }
}
