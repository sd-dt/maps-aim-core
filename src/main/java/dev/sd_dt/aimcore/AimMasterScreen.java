package dev.sd_dt.aimcore;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/**
 * 瞄准大师设置。
 *
 * 只保留 AIM_MODE / AIM_TIMER / AIM_TIMER_SOUND / AIM_TIMER_ENTITIES 这几项。
 * 灵敏度相关（源游戏、源灵敏度、鼠标倍率、应用到游戏）已移除 ——
 * 上一层「灵敏度调整」页面已经完整覆盖，重复设置只会互相打架。
 *
 * 转视角加速（azusa MouseMixin 的 aimScaleDeltas）依旧刻意不移植。
 */
public class AimMasterScreen extends ScrollScreen {

    private static final int MAX_CONTENT_WIDTH = 440;
    private static final int ROW_H = 22;
    private static final int CTRL_H = 18;

    private final net.minecraft.client.gui.screen.Screen parent;
    private final CrosshairConfig cfg = CrosshairConfig.get();

    private int contentWidth;
    private int left;

    public AimMasterScreen(net.minecraft.client.gui.screen.Screen parent) {
        super(Text.literal("瞄准大师"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        contentWidth = Math.min(MAX_CONTENT_WIDTH, Math.max(220, width - 16));
        left = (width - contentWidth) / 2;

        beginScrollLayout();
        final int baseTop = 34;
        int y = baseTop;

        addScrolled(ButtonWidget.builder(
                Text.literal("瞄准模式: " + (cfg.aimMode ? "开" : "关")), b -> {
                    cfg.aimMode = !cfg.aimMode;
                    cfg.save();
                    clearAndInit();
                }).position(left, y).size(contentWidth, CTRL_H).build());
        y += ROW_H;

        addScrolled(ButtonWidget.builder(
                Text.literal("瞄准计时: " + (cfg.aimTimerEnabled ? "开" : "关")), b -> {
                    cfg.aimTimerEnabled = !cfg.aimTimerEnabled;
                    cfg.save();
                    clearAndInit();
                }).position(left, y).size((contentWidth - 6) / 2, CTRL_H).build());

        addScrolled(ButtonWidget.builder(
                Text.literal("计时音效: " + (cfg.aimTimerSound ? "开" : "关")), b -> {
                    cfg.aimTimerSound = !cfg.aimTimerSound;
                    cfg.save();
                    clearAndInit();
                }).position(left + (contentWidth - 6) / 2 + 6, y).size((contentWidth - 6) / 2, CTRL_H).build());
        y += ROW_H;

        addScrolled(ButtonWidget.builder(Text.literal("白名单管理..."), b -> {
            if (this.client != null) this.client.setScreen(new AimTimerScreen(this));
        }).position(left, y).size(contentWidth, CTRL_H).build());
        y += ROW_H;

        int fw = Math.max(60, Math.min(110, contentWidth / 3));
        addDrawableChild(ButtonWidget.builder(Text.literal("返回"), b -> {
            if (this.client != null) this.client.setScreen(parent);
        }).position(left + contentWidth - fw, height - 26).size(fw, CTRL_H).build());

        finishScrollLayout(baseTop, y);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 12, 0xFFFFFFFF);
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal("灵敏度请在上层「灵敏度调整」里改"),
                left, height - 44, 0xFF808080);
        renderScrollbar(ctx);
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void close() { if (this.client != null) this.client.setScreen(parent); }
}
