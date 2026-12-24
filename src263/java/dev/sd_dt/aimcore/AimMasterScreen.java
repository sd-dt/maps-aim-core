package dev.sd_dt.aimcore;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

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

    private final net.minecraft.client.gui.screens.Screen parent;
    private final CrosshairConfig cfg = CrosshairConfig.get();

    private int contentWidth;
    private int left;

    public AimMasterScreen(net.minecraft.client.gui.screens.Screen parent) {
        super(Component.literal("瞄准大师"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        contentWidth = Math.min(MAX_CONTENT_WIDTH, Math.max(220, width - 16));
        left = (width - contentWidth) / 2;

        beginScrollLayout();
        final int baseTop = 34;
        int y = baseTop;

        addScrolled(Button.builder(
                Component.literal("瞄准模式: " + (cfg.aimMode ? "开" : "关")), b -> {
                    cfg.aimMode = !cfg.aimMode;
                    cfg.save();
                    rebuildWidgets();
                }).pos(left, y).size(contentWidth, CTRL_H).build());
        y += ROW_H;

        addScrolled(Button.builder(
                Component.literal("瞄准计时: " + (cfg.aimTimerEnabled ? "开" : "关")), b -> {
                    cfg.aimTimerEnabled = !cfg.aimTimerEnabled;
                    cfg.save();
                    rebuildWidgets();
                }).pos(left, y).size((contentWidth - 6) / 2, CTRL_H).build());

        addScrolled(Button.builder(
                Component.literal("计时音效: " + (cfg.aimTimerSound ? "开" : "关")), b -> {
                    cfg.aimTimerSound = !cfg.aimTimerSound;
                    cfg.save();
                    rebuildWidgets();
                }).pos(left + (contentWidth - 6) / 2 + 6, y).size((contentWidth - 6) / 2, CTRL_H).build());
        y += ROW_H;

        addScrolled(Button.builder(Component.literal("白名单管理..."), b -> {
            if (this.minecraft != null) this.minecraft.setScreenAndShow(new AimTimerScreen(this));
        }).pos(left, y).size(contentWidth, CTRL_H).build());
        y += ROW_H;

        int fw = Math.max(60, Math.min(110, contentWidth / 3));
        addRenderableWidget(Button.builder(Component.literal("返回"), b -> {
            if (this.minecraft != null) this.minecraft.setScreenAndShow(parent);
        }).pos(left + contentWidth - fw, height - 26).size(fw, CTRL_H).build());

        finishScrollLayout(baseTop, y);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        ctx.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        ctx.text(this.font,
                Component.literal("灵敏度请在上层「灵敏度调整」里改"),
                left, height - 44, 0xFF808080);
        renderScrollbar(ctx);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }
}
