package dev.sd_dt.aimcore;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;

/** 灵敏度调整：分组选择 + 灵敏度滑条 + DPI 滑条 + 应用。 */
public class SensitivityScreen extends Screen {

    private static final int MAX_CONTENT_WIDTH = 400;
    private static final int ROW_H = 24;
    private static final int CTRL_H = 20;

    private final Screen parent;
    private final CrosshairConfig cfg = CrosshairConfig.get();

    private int contentWidth;
    private int left;
    private int ctrlX;

    public SensitivityScreen(Screen parent) {
        super(Text.literal("灵敏度调整"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        contentWidth = Math.min(MAX_CONTENT_WIDTH, Math.max(180, width - 16));
        left = (width - contentWidth) / 2;
        ctrlX = left + contentWidth - 150;

        int y = 48;

        // 原游戏分组
        addDrawableChild(ButtonWidget.builder(Text.literal(SensitivityCalc.groupName(cfg.sensGroup)), ignored -> {
            cfg.sensGroup = (cfg.sensGroup + 1) % SensitivityCalc.groupCount();
            cfg.save();
            clearAndInit();
        }).position(ctrlX, y).size(150, CTRL_H).build());
        y += ROW_H;

        // 灵敏度（0.01 - 200，步进 0.01）
        addDrawableChild(new FloatSlider(ctrlX, y, 150, CTRL_H, "灵敏度", 0.01, 200.0, cfg.sensValue,
                v -> { cfg.sensValue = v; cfg.save(); }));
        y += ROW_H;

        // DPI
        addDrawableChild(new FloatSlider(ctrlX, y, 150, CTRL_H, "DPI", 100.0, 3200.0, (float) cfg.sensDpi,
                v -> { cfg.sensDpi = Math.round(v); cfg.save(); }));
        y += ROW_H + 8;

        // 应用
        addDrawableChild(ButtonWidget.builder(Text.literal("应用到游戏"), ignored -> {
            applyToGame();
            clearAndInit();
        }).position(ctrlX, y).size(150, CTRL_H).build());

        // 底部完成
        int footerY = height - 24;
        int fw = Math.max(60, Math.min(100, contentWidth / 3));
        int fx = (width - fw) / 2;
        addDrawableChild(ButtonWidget.builder(Text.literal("完成"), ignored -> {
            cfg.save();
            if (client != null) client.setScreen(parent);
        }).position(fx, footerY).size(fw, CTRL_H).build());
    }

    private void applyToGame() {
        try {
            double mcSens = SensitivityCalc.toMinecraft(cfg.sensGroup, cfg.sensValue);
            if (client != null && client.options != null) {
                client.options.getMouseSensitivity().setValue(mcSens);
                client.options.write();
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);

        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 14, 0xFFE8E8E8);

        String[] labels = {"原游戏", "游戏内灵敏度", "鼠标 DPI"};
        int ly = 48 + 5;
        for (int i = 0; i < labels.length; i++) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(labels[i]), left + 4, ly, 0xFFC8C8C8);
            ly += ROW_H;
        }

        double mcSens = SensitivityCalc.toMinecraft(cfg.sensGroup, cfg.sensValue);
        double cm360 = SensitivityCalc.cm360(cfg.sensGroup, cfg.sensValue, cfg.sensDpi);
        double deg = SensitivityCalc.degPerCount(cfg.sensGroup, cfg.sensValue);

        // 输入量纲提示：不同游戏填的数完全不同（Fortnite 是百分数），放结果区第一行
        int ry = 48 + ROW_H * 3 + 34;
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal(SensitivityCalc.hint(cfg.sensGroup)), left + 4, ry, 0xFF909090);
        ry += 14;
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal(String.format("Minecraft: %.3f", mcSens)), left + 4, ry, 0xFFE0C080);
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal(String.format("deg/count: %.5f", deg)),
                left + 4, ry + 12, 0xFFA0A0A0);
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal(String.format("eDPI: %.0f", (double) cfg.sensValue * cfg.sensDpi)),
                left + 4, ry + 24, 0xFFA0A0A0);
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal(String.format("cm/360: %.2f", cm360)), left + 4, ry + 36, 0xFFA0A0A0);
        if (SensitivityCalc.outOfRange(cfg.sensGroup, cfg.sensValue)) {
            ctx.drawTextWithShadow(this.textRenderer,
                    Text.literal("超出 MC 可表达范围（0.0096~0.6144 deg/count），已夹到边界"),
                    left + 4, ry + 52, 0xFFFF7070);
        }
    }

    @Override
    public boolean shouldPause() { return false; }

    private static class FloatSlider extends SliderWidget {
        private final String label;
        private final double min, max;
        private final FloatConsumer cb;

        FloatSlider(int x, int y, int w, int h, String label, double min, double max, float cur, FloatConsumer cb) {
            super(x, y, w, h, Text.empty(), (cur - min) / Math.max(0.0001, max - min));
            this.label = label;
            this.min = min;
            this.max = max;
            this.cb = cb;
            updateMessage();
        }

        private float value() {
            return (float) (min + this.value * (max - min));
        }

        @Override
        protected void updateMessage() {
            float v = value();
            if (max > 1000) {
                setMessage(Text.literal(String.format("%s: %d", label, Math.round(v))));
            } else {
                setMessage(Text.literal(String.format("%s: %.2f", label, v)));
            }
        }

        @Override
        protected void applyValue() {
            cb.accept(value());
        }
    }

    private interface FloatConsumer {
        void accept(float v);
    }
}
