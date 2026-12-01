package io.github.hjchoidata.ainpc.state;

import io.github.hjchoidata.ainpc.rules.PlayerRelationship;
import io.github.hjchoidata.ainpc.rules.RulesEngine;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

/**
 * 플레이어별 관계 상태를 월드 세이브(data/ainpc_relationships.dat)에 저장한다.
 * 값은 rules의 PlayerRelationship JSON 그대로라, 형식은 rules 모듈 한 곳이 정한다.
 */
public final class RelationshipState extends PersistentState {
    private static final String KEY = "ainpc_relationships";

    public static final Type<RelationshipState> TYPE =
            new Type<>(RelationshipState::new, RelationshipState::fromNbt, null);

    private final Map<UUID, PlayerRelationship> players = new HashMap<>();

    public static RelationshipState get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, KEY);
    }

    public PlayerRelationship get(UUID player, RulesEngine engine) {
        return players.computeIfAbsent(player, k -> {
            markDirty();
            return engine.newRelationship();
        });
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        NbtCompound map = new NbtCompound();
        players.forEach((uuid, rel) -> map.putString(uuid.toString(), rel.toJson()));
        nbt.put("players", map);
        return nbt;
    }

    private static RelationshipState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        RelationshipState state = new RelationshipState();
        NbtCompound map = nbt.getCompound("players");
        for (String key : map.getKeys()) {
            state.players.put(UUID.fromString(key), PlayerRelationship.fromJson(map.getString(key)));
        }
        return state;
    }
}
