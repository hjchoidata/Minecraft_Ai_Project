package io.github.hjchoidata.ainpc.dialogue;

import io.github.hjchoidata.ainpc.rules.Effect;
import java.util.List;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/** rules가 결정한 Effect만 월드에 적용한다. 이 클래스 밖에서 아이템을 주거나 빼는 코드는 없다. */
final class EffectApplier {
    private EffectApplier() {}

    static void apply(ServerPlayerEntity player, List<Effect> effects) {
        for (Effect effect : effects) {
            switch (effect) {
                case Effect.TakeItems t -> take(player.getInventory(), item(t.itemId()), t.count());
                case Effect.GiveItems g -> player.getInventory().offerOrDrop(new ItemStack(item(g.itemId()), g.count()));
                case Effect.QuestStateChanged q -> { /* 상태는 이미 rules가 바꿨다. 연출만 필요하면 여기서 */ }
                case Effect.AffinityChanged a -> { /* 호감도도 rules가 바꿨다 */ }
            }
        }
    }

    static Item item(String id) {
        return Registries.ITEM.get(Identifier.of(id));
    }

    static int count(PlayerInventory inv, String itemId) {
        return inv.count(item(itemId));
    }

    private static void take(PlayerInventory inv, Item item, int count) {
        int left = count;
        for (int i = 0; i < inv.size() && left > 0; i++) {
            ItemStack stack = inv.getStack(i);
            if (stack.isOf(item)) {
                int n = Math.min(left, stack.getCount());
                stack.decrement(n);
                left -= n;
            }
        }
        inv.markDirty();
    }
}
