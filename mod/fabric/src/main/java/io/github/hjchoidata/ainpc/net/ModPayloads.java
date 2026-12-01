package io.github.hjchoidata.ainpc.net;

import io.github.hjchoidata.ainpc.AiNpcMod;
import io.github.hjchoidata.ainpc.dialogue.DialogueService;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/**
 * 클라이언트 ↔ 서버 패킷. 클라이언트는 "말했다", "수락 버튼을 눌렀다", "닫았다"만 보낼 수 있다.
 * 게임 상태 변경은 전부 서버의 DialogueService → rules 판정을 거친다.
 */
public final class ModPayloads {
    private ModPayloads() {}

    /** S2C: 대화 화면 열기. */
    public record OpenDialogue(int entityId) implements CustomPayload {
        public static final Id<OpenDialogue> ID = new Id<>(AiNpcMod.id("open_dialogue"));
        public static final PacketCodec<RegistryByteBuf, OpenDialogue> CODEC =
                PacketCodec.tuple(PacketCodecs.VAR_INT, OpenDialogue::entityId, OpenDialogue::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** C2S: 플레이어 발화. */
    public record PlayerSay(int entityId, String text) implements CustomPayload {
        public static final Id<PlayerSay> ID = new Id<>(AiNpcMod.id("player_say"));
        public static final PacketCodec<RegistryByteBuf, PlayerSay> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, PlayerSay::entityId,
                PacketCodecs.STRING, PlayerSay::text,
                PlayerSay::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /**
     * S2C: NPC 대사. offeredQuestId가 비어 있지 않으면 화면에 [부탁 수락] 버튼을 띄운다.
     * questTitle은 버튼 옆에 보여줄 퀘스트 이름.
     */
    public record NpcSay(String text, String emotion, String offeredQuestId, String questTitle, boolean fallback)
            implements CustomPayload {
        public static final Id<NpcSay> ID = new Id<>(AiNpcMod.id("npc_say"));
        public static final PacketCodec<RegistryByteBuf, NpcSay> CODEC = PacketCodec.tuple(
                PacketCodecs.STRING, NpcSay::text,
                PacketCodecs.STRING, NpcSay::emotion,
                PacketCodecs.STRING, NpcSay::offeredQuestId,
                PacketCodecs.STRING, NpcSay::questTitle,
                PacketCodecs.BOOL, NpcSay::fallback,
                NpcSay::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** C2S: [부탁 수락] 버튼. 서버는 OFFERED 상태일 때만 받아들인다. */
    public record AcceptQuest(String questId) implements CustomPayload {
        public static final Id<AcceptQuest> ID = new Id<>(AiNpcMod.id("accept_quest"));
        public static final PacketCodec<RegistryByteBuf, AcceptQuest> CODEC =
                PacketCodec.tuple(PacketCodecs.STRING, AcceptQuest::questId, AcceptQuest::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** C2S: 대화 화면 닫기 → 대화 요약 저장. */
    public record CloseDialogue(int entityId) implements CustomPayload {
        public static final Id<CloseDialogue> ID = new Id<>(AiNpcMod.id("close_dialogue"));
        public static final PacketCodec<RegistryByteBuf, CloseDialogue> CODEC =
                PacketCodec.tuple(PacketCodecs.VAR_INT, CloseDialogue::entityId, CloseDialogue::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public static void registerServer(DialogueService dialogue) {
        PayloadTypeRegistry.playS2C().register(OpenDialogue.ID, OpenDialogue.CODEC);
        PayloadTypeRegistry.playS2C().register(NpcSay.ID, NpcSay.CODEC);
        PayloadTypeRegistry.playC2S().register(PlayerSay.ID, PlayerSay.CODEC);
        PayloadTypeRegistry.playC2S().register(AcceptQuest.ID, AcceptQuest.CODEC);
        PayloadTypeRegistry.playC2S().register(CloseDialogue.ID, CloseDialogue.CODEC);

        // 핸들러는 서버 스레드에서 실행된다
        ServerPlayNetworking.registerGlobalReceiver(PlayerSay.ID,
                (payload, context) -> dialogue.onPlayerSay(context.player(), payload.entityId(), payload.text()));
        ServerPlayNetworking.registerGlobalReceiver(AcceptQuest.ID,
                (payload, context) -> dialogue.onAcceptQuest(context.player(), payload.questId()));
        ServerPlayNetworking.registerGlobalReceiver(CloseDialogue.ID,
                (payload, context) -> dialogue.onClose(context.player()));
    }
}
