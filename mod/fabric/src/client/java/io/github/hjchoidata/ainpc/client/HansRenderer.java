package io.github.hjchoidata.ainpc.client;

import io.github.hjchoidata.ainpc.entity.HansEntity;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.util.Identifier;

/** MVP는 바닐라 플레이어 모델과 스티브 스킨을 쓴다. 전용 스킨은 이후에. */
public final class HansRenderer extends BipedEntityRenderer<HansEntity, BipedEntityModel<HansEntity>> {
    private static final Identifier TEXTURE = Identifier.ofVanilla("textures/entity/player/wide/steve.png");

    public HansRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new BipedEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER)), 0.5f);
    }

    @Override
    public Identifier getTexture(HansEntity entity) {
        return TEXTURE;
    }
}
