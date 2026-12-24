package dev.sd_dt.aimcore;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/**
 * CS 移动设置。
 *
 * 这里只保留「不改速度」的项：连跳、禁用疾跑。
 * 原 MineHop 那套 sv_gravity / sv_jump_impulse / sv_airaccelerate 已经移除 ——
 * 它们本质是改速度，在第三方服务器会被判定位移不符。
 */
public class CsMovementScreen extends ScrollScreen {

    private static final int MAX_CONTENT_WIDTH = 440;
    private static final int ROW_H = 22;
    private static final int CTRL_H = 18;
    private static final int SLIDER_W = 150;
    private static final int NUM_W = 44;
    private static final int NUM_GAP = 4;

    private final net.minecraft.client.gui.screens.Screen parent;
    private final CrosshairConfig cfg = CrosshairConfig.get();

    private int contentWidth;
    private int left;
    private int ctrlX;

    public CsMovementScreen(net.minecraft.client.gui.screens.Screen parent) {
        super(Component.literal("CS 移动系统"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        contentWidth = Math.min(MAX_CONTENT_WIDTH, Math.max(220, width - 16));
        left = (width - contentWidth) / 2;
        ctrlX = left + contentWidth - SLIDER_W - NUM_GAP - NUM_W;

        beginScrollLayout();
        final int baseTop = 34;
        int y = baseTop;

        addScrolled(Button.builder(
                Component.literal("CS 移动: " + (cfg.csMovement ? "开" : "关")), b -> {
                    cfg.csMovement = !cfg.csMovement;
                    if (!cfg.csMovement) CsMovement.reset();
                    cfg.save();
                    rebuildWidgets();
                }).pos(left, y).size(contentWidth, CTRL_H).build());
        y += ROW_H;

        y = toggle(y, "CS 移动模型(实验)", cfg.csSourceModel, () -> cfg.csSourceModel = !cfg.csSourceModel);

        y = toggle(y, "禁用疾跑", cfg.disableSprint, () -> cfg.disableSprint = !cfg.disableSprint);

        y = toggle(y, "开发者选项", cfg.devOptions, () -> cfg.devOptions = !cfg.devOptions);

        // 参数调整默认隐藏，只在开发者选项打开时显示
        if (cfg.devOptions) {
            // CS2 官方 cvar 默认：sv_friction 5.2 / sv_accelerate 5.5 / sv_stopspeed 80 / sv_airaccelerate 12
            y = row(y, "sv_friction 摩擦", 0f, 10f, cfg.svFriction, 0.1f, v -> cfg.svFriction = v);
            y = row(y, "sv_accelerate 加速", 0f, 10f, cfg.svAccelerate, 0.1f, v -> cfg.svAccelerate = v);
            y = row(y, "sv_stopspeed 停速阈值", 0f, 200f, cfg.svStopSpeed, 5f, v -> cfg.svStopSpeed = v);
            y = row(y, "sv_airaccelerate 空中加速", 0f, 20f, cfg.svAirAccelerate, 0.5f, v -> cfg.svAirAccelerate = v);
            y = row(y, "sv_air_max_wishspeed", 0f, 60f, cfg.svMaxAirSpeed, 1f, v -> cfg.svMaxAirSpeed = v);
            y = row(y, "speed_cap 水平速度上限(格/tick, 0=默认0.335)", 0f, 1f, cfg.speedCap, 0.01f, v -> cfg.speedCap = v);
        }

        y += 4;

        int fw = Math.max(60, Math.min(110, contentWidth / 3));
        addRenderableWidget(Button.builder(Component.literal("恢复默认"), b -> {
            resetDefaults();
            rebuildWidgets();
        }).pos(left, height - 26).size(fw, CTRL_H).build());

        addRenderableWidget(Button.builder(Component.literal("返回"), b -> {
            if (this.minecraft != null) this.minecraft.setScreenAndShow(parent);
        }).pos(left + contentWidth - fw, height - 26).size(fw, CTRL_H).build());

        finishScrollLayout(baseTop, y);
    }

    private void resetDefaults() {
        cfg.csMovement = false;
        cfg.autoBhop = false;
        cfg.csSourceModel = false;
        cfg.csAirSteer = 0.35f;
        cfg.disableSprint = false;
        // Valve 官方 CS2 cvar 默认值（见 CrosshairConfig 里的注释）
        cfg.svFriction = 5.2f;
        cfg.svAccelerate = 5.5f;
        cfg.svAirAccelerate = 12.0f;
        cfg.svMaxAirSpeed = 30.0f;
        cfg.svStopSpeed = 80.0f;
        cfg.speedCap = 0.0f;
        cfg.save();
    }

    private interface NumCB { void accept(float v); }

    private int row(int y, String label, float min, float max, float cur, float step, NumCB cb) {
        NumSlider sl = new NumSlider(ctrlX, y, SLIDER_W, CTRL_H, label, min, max, cur, step, cb);
        addScrolled(sl);

        var tf = new net.minecraft.client.gui.components.EditBox(
                this.font, ctrlX + SLIDER_W + NUM_GAP, y, NUM_W, CTRL_H, Component.empty());
        tf.setMaxLength(10);
        tf.setValue(fmt(cur));
        sl.bind(tf);
        tf.setResponder(s -> {
            try { sl.setFromField(Float.parseFloat(s.trim())); } catch (Exception ignored) {}
        });
        addScrolled(tf);
        return y + ROW_H;
    }

    private int toggle(int y, String label, boolean cur, Runnable flip) {
        addScrolled(Button.builder(
                Component.literal(label + ": " + (cur ? "开" : "关")), b -> {
                    flip.run();
                    cfg.save();
                    rebuildWidgets();
                }).pos(ctrlX, y).size(SLIDER_W + NUM_GAP + NUM_W, CTRL_H).build());
        return y + ROW_H;
    }

    static String fmt(float v) {
        if (Math.abs(v - Math.round(v)) < 0.001f) return String.format("%.1f", v);
        return String.format("%.2f", v);
    }

    private static class NumSlider extends AbstractSliderButton {
        private final String label;
        private final float min, max, step;
        private final NumCB cb;
        private net.minecraft.client.gui.components.EditBox field;

        NumSlider(int x, int y, int w, int h, String label, float min, float max, float cur, float step, NumCB cb) {
            super(x, y, w, h, Component.empty(), (cur - min) / Math.max(0.0001f, max - min));
            this.label = label; this.min = min; this.max = max; this.step = step; this.cb = cb;
            updateMessage();
        }

        void bind(net.minecraft.client.gui.components.EditBox f) { this.field = f; f.setValue(fmt(value())); }

        float value() {
            float raw = min + (float) this.value * (max - min);
            float q = Math.round(raw / step) * step;
            return Math.max(min, Math.min(max, q));
        }

        void setFromField(float v) {
            v = Math.max(min, Math.min(max, v));
            this.setValue((v - min) / Math.max(0.0001f, max - min));
            updateMessage();
            cb.accept(v);
        }

        @Override protected void updateMessage() {
            setMessage(Component.literal(label + ": " + fmt(value())));
        }

        @Override protected void applyValue() {
            float v = value();
            cb.accept(v);
            if (field != null && !field.isFocused()) field.setValue(fmt(v));
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        ctx.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        ctx.text(this.font,
                Component.literal(String.format("模型: %s（CS 的 Friction/Accelerate 公式，速度上限 = MC 移动速度 × 2.381）",
                        cfg.csSourceModel ? "Source" : "原版")),
                left, height - 64, 0xFF808080);
        ctx.text(this.font,
                Component.literal(String.format("速度上限: %.3f 格/tick（≈%.1f 格/秒），连跳不会突破这个值",
                        cfg.speedCap > 0.01f ? cfg.speedCap : 0.335f,
                        (cfg.speedCap > 0.01f ? cfg.speedCap : 0.335f) * 20.0)),
                left, height - 52, 0xFF808080);
        ctx.text(this.font,
                Component.literal(cfg.devOptions
                        ? "开发者选项已开启：下方为 sv_* 参数调整（调完退出界面即保存）"
                        : "连跳: 原版自带（按住跳跃键即可）；急停: 反按方向键，约 1 tick 进精确区"),
                left, height - 40, 0xFF808080);
        renderScrollbar(ctx);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        cfg.save();   // 拖动滑条时不落盘，离开界面时统一保存，避免每帧写文件
        if (this.minecraft != null) this.minecraft.setScreenAndShow(parent);
    }
}
