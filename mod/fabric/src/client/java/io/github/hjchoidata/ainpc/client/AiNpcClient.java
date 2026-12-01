package io.github.hjchoidata.ainpc.client;

import io.github.hjchoidata.ainpc.entity.ModEntities;
import io.github.hjchoidata.ainpc.net.ModPayloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class AiNpcClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ModEntities.HANS, HansRenderer::new);

        ClientPlayNetworking.registerGlobalReceiver(ModPayloads.OpenDialogue.ID,
                (payload, context) -> context.client().setScreen(new DialogueScreen(payload.entityId())));

        ClientPlayNetworking.registerGlobalReceiver(ModPayloads.NpcSay.ID, (payload, context) -> {
            if (context.client().currentScreen instanceof DialogueScreen screen) {
                screen.onNpcSay(payload);
            }
        });
    }
}
