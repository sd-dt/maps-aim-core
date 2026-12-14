package dev.sd_dt.aimcore;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.List;

/**
 * 白名单逐条编辑界面。
 *
 * 每条一行：可改文字的输入框 + 删除按钮。改名是「直接改框里的字」，
 * 逐字编辑只动内存，离开界面时统一落盘（避免每敲一个字写一次 config）。
 */
public class WhitelistScreen extends ScrollScreen {

    private static final int MAX_CONTENT_WIDTH = 440;
    private static final int ROW_H = 22;
    private static final int CTRL_H = 18;
    private static final int DEL_W = 56;

    private final Screen parent;

    private int contentWidth;
    private int left;
    private String status = "";

    public WhitelistScreen(Screen parent) {
        super(Text.literal("白名单编辑"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        contentWidth = Math.min(MAX_CONTENT_WIDTH, Math.max(240, width - 16));
        left = (width - contentWidth) / 2;

        beginScrollLayout();
        final int baseTop = 30;
        int y = baseTop;

        // ---- 顶部：新增一条 ----
        int addW = 56;
        int tfW = contentWidth - addW - 4;
        TextFieldWidget input = new TextFieldWidget(this.textRenderer, left, y, tfW, CTRL_H,
                Text.literal("实体名 / id / 玩家名"));
        input.setMaxLength(64);
        input.setText("");
        addScrolled(input);
        addScrolled(ButtonWidget.builder(Text.literal("添加"), b -> {
            status = AimTimerHud.addEntry(input.getText());
            clearAndInit();
        }).position(left + tfW + 4, y).size(addW, CTRL_H).build());
        y += ROW_H + 4;

        // ---- 逐条编辑 ----
        List<String> list = AimTimerHud.entries();
        if (list.isEmpty()) {
            y += ROW_H;
        } else {
            for (int i = 0; i < list.size(); i++) {
                final int idx = i;
                String cur = list.get(i) == null ? "" : list.get(i);

                TextFieldWidget f = new TextFieldWidget(this.textRenderer, left, y,
                        contentWidth - DEL_W - 4, CTRL_H, Text.empty());
                f.setMaxLength(64);
                f.setText(cur);
                f.setChangedListener(s -> AimTimerHud.setEntryRaw(idx, s));
                addScrolled(f);

                addScrolled(ButtonWidget.builder(Text.literal("删除"), b -> {
                    status = AimTimerHud.removeEntry(idx);
                    clearAndInit();
                }).position(left + contentWidth - DEL_W, y).size(DEL_W, CTRL_H).build());

                y += ROW_H;
            }
        }

        // ---- 底部按钮 ----
        int fw = Math.max(64, Math.min(110, contentWidth / 3));
        addDrawableChild(ButtonWidget.builder(Text.literal("全部清空"), b -> {
            AimTimerHud.entries().clear();
            AimTimerHud.saveConfig();
            status = "白名单已清空";
            clearAndInit();
        }).position(left, height - 26).size(fw, CTRL_H).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("完成"), b -> {
            AimTimerHud.saveConfig();
            if (this.client != null) this.client.setScreen(parent);
        }).position(left + contentWidth - fw, height - 26).size(fw, CTRL_H).build());

        finishScrollLayout(baseTop, y);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 12, 0xFFFFFFFF);

        int y = 30 + ROW_H + 4;
        List<String> list = AimTimerHud.entries();
        if (list.isEmpty()) {
            ctx.drawTextWithShadow(this.textRenderer,
                    Text.literal("（白名单是空的，上面输入名字或 id 添加）"), left + 4, y, 0xFF888888);
        }
        if (!status.isEmpty()) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(status), left + 4, height - 40, 0xFFDDDDDD);
        }
        renderScrollbar(ctx);
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void close() {
        // 逐字编辑只在内存里，退出时统一落盘
        AimTimerHud.saveConfig();
        if (this.client != null) this.client.setScreen(parent);
    }
}
