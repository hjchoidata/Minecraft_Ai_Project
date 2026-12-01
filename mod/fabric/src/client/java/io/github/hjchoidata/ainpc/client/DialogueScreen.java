package io.github.hjchoidata.ainpc.client;

import io.github.hjchoidata.ainpc.net.ModPayloads;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * 전용 대화 화면. 자유 입력(한국어) → Enter로 전송, NPC 대사는 위쪽에 쌓인다.
 * NPC가 부탁을 제안하면 [부탁 수락] 버튼이 뜬다. 수락은 LLM이 아니라 플레이어의 게임 행동이다.
 */
public final class DialogueScreen extends Screen {
    private static final int MAX_LINES = 8;
    private static final int PANEL_WIDTH = 320;

    private final int entityId;
    private final List<Text> lines = new ArrayList<>();
    private TextFieldWidget input;
    private ButtonWidget acceptButton;
    private String offeredQuestId = "";
    private boolean waiting;

    public DialogueScreen(int entityId) {
        super(Text.translatable("ainpc.dialogue.title", Text.translatable("entity.ainpc.hans")));
        this.entityId = entityId;
    }

    @Override
    protected void init() {
        int left = (width - PANEL_WIDTH) / 2;
        String previous = input == null ? "" : input.getText();
        input = new TextFieldWidget(textRenderer, left, height - 40, PANEL_WIDTH - 90, 20,
                Text.translatable("ainpc.dialogue.input"));
        input.setMaxLength(200);
        input.setText(previous);
        input.setPlaceholder(Text.translatable("ainpc.dialogue.input"));
        addDrawableChild(input);
        setInitialFocus(input);

        acceptButton = ButtonWidget.builder(Text.translatable("ainpc.dialogue.accept"), b -> accept())
                .dimensions(left + PANEL_WIDTH - 85, height - 40, 85, 20)
                .build();
        acceptButton.visible = !offeredQuestId.isEmpty();
        addDrawableChild(acceptButton);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            send();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void send() {
        String text = input.getText().strip();
        if (text.isEmpty() || waiting) {
            return;
        }
        addLine(Text.translatable("ainpc.dialogue.you").append(": " + text));
        input.setText("");
        waiting = true;
        ClientPlayNetworking.send(new ModPayloads.PlayerSay(entityId, text));
    }

    private void accept() {
        if (!offeredQuestId.isEmpty()) {
            ClientPlayNetworking.send(new ModPayloads.AcceptQuest(offeredQuestId));
            offeredQuestId = "";
            acceptButton.visible = false;
        }
    }

    void onNpcSay(ModPayloads.NpcSay payload) {
        waiting = false;
        addLine(Text.translatable("entity.ainpc.hans").append(": " + payload.text()));
        offeredQuestId = payload.offeredQuestId();
        if (acceptButton != null) {
            acceptButton.visible = !offeredQuestId.isEmpty();
            if (!offeredQuestId.isEmpty()) {
                acceptButton.setMessage(Text.translatable("ainpc.dialogue.accept").append(": " + payload.questTitle()));
            }
        }
    }

    private void addLine(Text line) {
        lines.add(line);
        while (lines.size() > MAX_LINES) {
            lines.remove(0);
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        int left = (width - PANEL_WIDTH) / 2;
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 20, 0xFFFFFF);

        int y = height - 52;
        List<Text> shown = new ArrayList<>(lines);
        if (waiting) {
            shown.add(Text.translatable("ainpc.dialogue.thinking"));
        }
        for (int i = shown.size() - 1; i >= 0 && y > 40; i--) {
            int h = textRenderer.wrapLines(shown.get(i), PANEL_WIDTH).size() * textRenderer.fontHeight;
            y -= h + 4;
            context.drawTextWrapped(textRenderer, shown.get(i), left, y, PANEL_WIDTH, 0xFFFFFF);
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void close() {
        ClientPlayNetworking.send(new ModPayloads.CloseDialogue(entityId));
        super.close();
    }
}
