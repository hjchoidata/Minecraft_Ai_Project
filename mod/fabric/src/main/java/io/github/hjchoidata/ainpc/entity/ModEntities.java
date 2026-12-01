package io.github.hjchoidata.ainpc.entity;

import io.github.hjchoidata.ainpc.AiNpcMod;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;

public final class ModEntities {
    public static final EntityType<HansEntity> HANS = Registry.register(
            Registries.ENTITY_TYPE,
            AiNpcMod.id("hans"),
            EntityType.Builder.create(HansEntity::new, SpawnGroup.MISC)
                    .dimensions(0.6f, 1.95f)
                    .maxTrackingRange(10)
                    .build("hans"));

    private ModEntities() {}

    public static void register() {
        FabricDefaultAttributeRegistry.register(HANS, HansEntity.createHansAttributes());
    }
}
