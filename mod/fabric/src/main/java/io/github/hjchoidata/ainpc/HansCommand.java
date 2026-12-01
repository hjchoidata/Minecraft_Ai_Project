package io.github.hjchoidata.ainpc;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.hjchoidata.ainpc.dialogue.DialogueService;
import io.github.hjchoidata.ainpc.entity.HansEntity;
import io.github.hjchoidata.ainpc.entity.ModEntities;
import io.github.hjchoidata.ainpc.rules.PlayerRelationship;
import io.github.hjchoidata.ainpc.rules.RulesEngine;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;

/**
 * 개발·시연용 명령.
 * <ul>
 *   <li>{@code /hans spawn} — 내 위치에 한스를 소환 (OP)</li>
 *   <li>{@code /hans status} — 나와 한스의 관계 상태 보기</li>
 *   <li>{@code /hans abandon <quest_id>} — 진행 중인 부탁 포기</li>
 * </ul>
 */
final class HansCommand {
    private HansCommand() {}

    static void register(CommandDispatcher<ServerCommandSource> dispatcher, DialogueService dialogue) {
        dispatcher.register(CommandManager.literal("hans")
                .then(CommandManager.literal("spawn")
                        .requires(src -> src.hasPermissionLevel(2))
                        .executes(ctx -> {
                            ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
                            ServerWorld world = player.getServerWorld();
                            HansEntity hans = ModEntities.HANS.create(world);
                            if (hans == null) {
                                return 0;
                            }
                            hans.refreshPositionAndAngles(player.getX(), player.getY(), player.getZ(), player.getYaw(), 0f);
                            world.spawnEntity(hans);
                            ctx.getSource().sendFeedback(() -> Text.literal("한스를 소환했습니다."), false);
                            return 1;
                        }))
                .then(CommandManager.literal("status")
                        .executes(ctx -> {
                            ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
                            RulesEngine engine = dialogue.engine();
                            PlayerRelationship rel = dialogue.relationship(player);
                            String msg = "호감도 " + rel.affinity() + " (" + engine.tier(rel).label() + "), 퀘스트 " + rel.quests();
                            ctx.getSource().sendFeedback(() -> Text.literal(msg), false);
                            return 1;
                        }))
                .then(CommandManager.literal("abandon")
                        .then(CommandManager.argument("quest_id", StringArgumentType.word())
                                .executes(ctx -> {
                                    ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
                                    String questId = StringArgumentType.getString(ctx, "quest_id");
                                    boolean changed = dialogue.onAbandon(player, questId);
                                    ctx.getSource().sendFeedback(() -> Text.literal(
                                            changed ? "부탁을 포기했습니다: " + questId : "포기할 수 있는 부탁이 아닙니다."), false);
                                    return changed ? 1 : 0;
                                }))));
    }
}
