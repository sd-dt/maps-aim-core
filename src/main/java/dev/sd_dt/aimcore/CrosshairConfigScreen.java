package dev.sd_dt.aimcore;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;

/**
 * 准星设置界面。
 * 布局思路照搬 instance-mover：内容宽度自适应居中、累加式 y、Builder.position().size()。
 */
public class CrosshairConfigScreen extends ScrollScreen {

    private static final int MAX_CONTENT_WIDTH = 420;
    private static final int ROW_H = 22;
    private static final int CTRL_H = 20;
    private static final int PREVIEW_H = 96;
    private static final int SLIDER_W = 106;   // 滑条宽（收缩给输入框腾位置）
    private static final int NUM_W = 40;       // 数字输入框宽
    private static final int NUM_GAP = 4;

    private final Screen parent;
    private final CrosshairConfig cfg = CrosshairConfig.get();

    private boolean dumped = false;
    private int contentWidth;
    private int left;
    private int ctrlX;
    private String statusMsg = "";

    public CrosshairConfigScreen(Screen parent) {
        super(Text.literal("准星设置"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        contentWidth = Math.min(MAX_CONTENT_WIDTH, Math.max(160, width - 16));
        left = (width - contentWidth) / 2;
        ctrlX = left + contentWidth - 150;

        boolean dense = height < 340;

        beginScrollLayout();
        final int baseTop = (dense ? 36 : PREVIEW_H + 8) + 4;
        int y = baseTop;

        // 样式
        addScrolled(ButtonWidget.builder(Text.literal(styleName(cfg.style)), ignored -> {
            int before = cfg.style;
            cfg.style = (cfg.style + 1) % 5;
            System.out.println(String.format("[aimcore] STYLE %d -> %d (%s)", before, cfg.style, styleName(cfg.style)));
            cfg.save();
            clearAndInit();
        }).position(ctrlX, y).size(150, CTRL_H).build());
        y += ROW_H;

        // 颜色
        addScrolled(ButtonWidget.builder(Text.literal(colorName(cfg.color)), ignored -> {
            cfg.color = nextColor(cfg.color);
            cfg.save();
            clearAndInit();
        }).position(ctrlX, y).size(150, CTRL_H).build());
        y += ROW_H;

        // 轮廓
        addScrolled(ButtonWidget.builder(Text.literal(outlineName(cfg.outlineMode)), ignored -> {
            cfg.outlineMode = (cfg.outlineMode + 1) % 3;
            cfg.save();
            clearAndInit();
        }).position(ctrlX, y).size(150, CTRL_H).build());
        y += ROW_H;

        // 粗细
        {
            FloatSlider sl = new FloatSlider(ctrlX, y, SLIDER_W, CTRL_H, "粗细(px)", 0.1f, 16f, cfg.thickness, 0.05f,
                    new FloatCB() { @Override public void accept(float v) { cfg.thickness = v; cfg.save(); } });
            net.minecraft.client.gui.widget.TextFieldWidget tf =
                    numField(ctrlX + SLIDER_W + NUM_GAP, y, cfg.thickness);
            sl.bindField(tf);
            tf.setChangedListener(str -> {
                try { sl.setFromField(Float.parseFloat(str.trim())); } catch (Exception ignored) {}
            });
            addScrolled(sl);
            addScrolled(tf);
        }
        y += ROW_H;

        // 中心点
        addScrolled(ButtonWidget.builder(Text.literal(cfg.dot ? "是" : "否"), ignored -> {
            cfg.dot = !cfg.dot;
            cfg.save();
            clearAndInit();
        }).position(ctrlX, y).size(150, CTRL_H).build());
        y += ROW_H;

        // 点大小
        {
            FloatSlider sl = new FloatSlider(ctrlX, y, SLIDER_W, CTRL_H, "点大小", 0.5f, 16f, cfg.dotSize, 0.5f,
                    new FloatCB() { @Override public void accept(float v) { cfg.dotSize = v; cfg.save(); } });
            net.minecraft.client.gui.widget.TextFieldWidget tf =
                    numField(ctrlX + SLIDER_W + NUM_GAP, y, cfg.dotSize);
            sl.bindField(tf);
            tf.setChangedListener(str -> {
                try { sl.setFromField(Float.parseFloat(str.trim())); } catch (Exception ignored) {}
            });
            addScrolled(sl);
            addScrolled(tf);
        }
        y += ROW_H;

        // 长度
        {
            FloatSlider sl = new FloatSlider(ctrlX, y, SLIDER_W, CTRL_H, "长度(px)", 0f, 32f, cfg.length, 0.5f,
                    new FloatCB() { @Override public void accept(float v) { cfg.length = v; cfg.save(); } });
            net.minecraft.client.gui.widget.TextFieldWidget tf =
                    numField(ctrlX + SLIDER_W + NUM_GAP, y, cfg.length);
            sl.bindField(tf);
            tf.setChangedListener(str -> {
                try { sl.setFromField(Float.parseFloat(str.trim())); } catch (Exception ignored) {}
            });
            addScrolled(sl);
            addScrolled(tf);
        }
        y += ROW_H;

        // 间隙
        {
            FloatSlider sl = new FloatSlider(ctrlX, y, SLIDER_W, CTRL_H, "间隙(px)", 0f, 32f, cfg.gap, 0.5f,
                    new FloatCB() { @Override public void accept(float v) { cfg.gap = v; cfg.save(); } });
            net.minecraft.client.gui.widget.TextFieldWidget tf =
                    numField(ctrlX + SLIDER_W + NUM_GAP, y, cfg.gap);
            sl.bindField(tf);
            tf.setChangedListener(str -> {
                try { sl.setFromField(Float.parseFloat(str.trim())); } catch (Exception ignored) {}
            });
            addScrolled(sl);
            addScrolled(tf);
        }
        y += ROW_H;

        // 参考高度（= CS 的 cl_crosshair_screen_height）：上面的 px 是在这个高度下量的
        addScrolled(ButtonWidget.builder(Text.literal(refHeightLabel(cfg)), ignored -> {
            cfg.refHeight = nextRefHeight(cfg.refHeight);
            cfg.save();
            clearAndInit();
        }).position(ctrlX, y).size(150, CTRL_H).build());
        y += ROW_H;

        // T 形准星
        addScrolled(ButtonWidget.builder(Text.literal(cfg.tShape ? "是" : "否"), ignored -> {
            cfg.tShape = !cfg.tShape;
            cfg.save();
            clearAndInit();
        }).position(ctrlX, y).size(150, CTRL_H).build());
        y += ROW_H;

        // 启用准星
        addScrolled(ButtonWidget.builder(Text.literal(cfg.enabled ? "开" : "关"), ignored -> {
            cfg.enabled = !cfg.enabled;
            cfg.save();
            clearAndInit();
        }).position(ctrlX, y).size(150, CTRL_H).build());
        y += ROW_H;

        // 隐藏原版准星
        addScrolled(ButtonWidget.builder(Text.literal(cfg.hideVanilla ? "开" : "关"), ignored -> {
            cfg.hideVanilla = !cfg.hideVanilla;
            cfg.save();
            clearAndInit();
        }).position(ctrlX, y).size(150, CTRL_H).build());
        y += ROW_H;

        // 关闭其它准星模组
        addScrolled(ButtonWidget.builder(Text.literal(cfg.autoDisableOthers ? "开" : "关"), ignored -> {
            cfg.autoDisableOthers = !cfg.autoDisableOthers;
            cfg.save();
            clearAndInit();
        }).position(ctrlX, y).size(150, CTRL_H).build());
        y += ROW_H;

        // 导入 CS2 准星
        addScrolled(ButtonWidget.builder(Text.literal("导入 CS2 准星..."), ignored -> {
            if (this.client != null) this.client.setScreen(new CsImportScreen(this));
        }).position(ctrlX, y).size(150, CTRL_H).build());
        y += ROW_H;

        // ---- Map AimCore 专属分享码：macmc-<14 字符> ----
        {
            int bw = 52;
            int labelW = 46;
            int fieldW = Math.max(80, contentWidth - labelW - bw * 2 - 10);
            net.minecraft.client.gui.widget.TextFieldWidget codeField =
                    new net.minecraft.client.gui.widget.TextFieldWidget(
                            this.textRenderer, left + labelW, y, fieldW, CTRL_H, Text.literal("分享码"));
            codeField.setMaxLength(48);
            codeField.setText(CrosshairCode.encode());
            addScrolled(codeField);

            addScrolled(ButtonWidget.builder(Text.literal("复制"), ignored -> {
                String code = codeField.getText();
                try {
                    this.client.keyboard.setClipboard(code);
                    statusMsg = "已复制: " + code;
                } catch (Throwable t) {
                    statusMsg = "复制失败，可选中输入框手动 Ctrl+C";
                }
            }).position(left + labelW + fieldW + 4, y).size(bw, CTRL_H).build());

            addScrolled(ButtonWidget.builder(Text.literal("导入"), ignored -> {
                String err = CrosshairCode.decode(codeField.getText());
                if (err == null) {
                    statusMsg = "已导入分享码";
                    clearAndInit();
                } else {
                    statusMsg = "导入失败: " + err;
                }
            }).position(left + labelW + fieldW + bw + 8, y).size(bw, CTRL_H).build());
        }
        y += ROW_H;

        // ---- 底部按钮：等分、居中、贴底 ----
        int footerY = height - 24;
        int gap = contentWidth >= 400 ? 6 : 4;
        int bw = Math.max(60, Math.min(100, (contentWidth - gap) / 2));
        int totalW = bw * 2 + gap;
        int x = (width - totalW) / 2;

        addDrawableChild(ButtonWidget.builder(Text.literal("完成"), ignored -> {
            cfg.save();
            if (client != null) client.setScreen(parent);
        }).position(x, footerY).size(bw, 20).build());

        finishScrollLayout(baseTop, y + CTRL_H);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        if (!dumped) {
            dumped = true;
            System.out.println("[aimcore] CFG widgets:" + dumpWidgets());
        }
        System.out.println(String.format("[aimcore] CFG click %.1f,%.1f", click.x(), click.y()));

        // 先走手动分发：直接遍历 children，命中按钮就调 onPress，绕过 isInteractable/isValidClickButton 等检查
        if (handleManualClick(click.x(), click.y())) {
            return true;
        }
        // 没命中按钮则交给原版（滑条需要它）
        return super.mouseClicked(click, doubled);
    }

/**
     * 手动点击分发。先遍历找出目标按钮，遍历结束后再触发 onPress。
     * onPress 里的 clearAndInit() 会清空 children，遍历中调用会抛 ConcurrentModificationException
     * —— 这正是「样式完全按不动」的原因。
     */
    public boolean handleManualClick(double gx, double gy) {
        net.minecraft.client.gui.widget.ButtonWidget hit = null;
        int hitIdx = -1;
        int i = 0;
        for (net.minecraft.client.gui.Element el : this.children()) {
            if (el instanceof net.minecraft.client.gui.widget.ButtonWidget) {
                net.minecraft.client.gui.widget.ButtonWidget w =
                        (net.minecraft.client.gui.widget.ButtonWidget) el;
                if (w.active && w.visible
                        && gx >= w.getX() && gy >= w.getY()
                        && gx < w.getX() + w.getWidth()
                        && gy < w.getY() + w.getHeight()) {
                    hit = w;
                    hitIdx = i;
                    break;
                }
            }
            i++;
        }
        if (hit == null) return false;

        System.out.println(String.format(
                "[aimcore] MANUAL hit #%d btn[%d,%d %dx%d] at %.0f,%.0f",
                hitIdx, hit.getX(), hit.getY(), hit.getWidth(), hit.getHeight(), gx, gy));
        try {
            hit.onPress(null);
        } catch (Throwable ex) {
            System.out.println(String.format("[aimcore] onPress threw: %s", String.valueOf(ex)));
        }
        return true;
    }

    /** 诊断：把每个控件的实际几何打出来 */
    public String dumpWidgets() {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        for (net.minecraft.client.gui.Element e : this.children()) {
            if (e instanceof net.minecraft.client.gui.widget.ClickableWidget) {
                net.minecraft.client.gui.widget.ClickableWidget w =
                        (net.minecraft.client.gui.widget.ClickableWidget) e;
                sb.append(String.format(" #%d %s \"%s\" [%d,%d %dx%d a=%s v=%s]",
                        i, e.getClass().getSimpleName(),
                        w.getMessage().getString(),
                        w.getX(), w.getY(), w.getWidth(), w.getHeight(),
                        String.valueOf(w.active), String.valueOf(w.visible)));
            }
            i++;
        }
        return sb.toString();
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);

        boolean dense = height < 340;

        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 8, 0xFFFFFFFF);

        if (!dense) {
            int pvTop = 24;
            int pvBottom = PREVIEW_H;

            int bx1 = left;
            int bx2 = left + contentWidth;
            ctx.fill(bx1, pvTop, bx2, pvBottom, 0xFF141414);
            ctx.fill(bx1, pvTop, bx2, pvTop + 1, 0xFF404040);
            ctx.fill(bx1, pvBottom - 1, bx2, pvBottom, 0xFF404040);

            int cx = left + contentWidth / 2;
            int cy = (pvTop + pvBottom) / 2;
            int extra = cfg.style >= 2 ? 3 : 0;
            CrosshairRenderer.drawAt(ctx, cx, cy, cfg, extra);

            // 尺寸换算自检：CS 像素 → 本屏物理像素，换分辨率后大小才对得上 CS2
            String info;
            if (this.client != null && this.client.getWindow() != null) {
                int gui = Math.max(1, this.client.getWindow().getScaleFactor());
                int ph = this.client.getWindow().getHeight();
                if (cfg.refHeight > 0) {
                    info = String.format("尺寸 = CS 像素 @%dp → 本屏 ×%.2f（物理 %d / GUI %d）",
                            cfg.refHeight, ph / (float) cfg.refHeight, ph, gui);
                } else {
                    info = String.format("尺寸 = GUI 像素（旧模式，未按分辨率换算）GUI %d", gui);
                }
            } else {
                info = "尺寸 = CS 像素";
            }
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(info), bx1 + 3, pvBottom - 10, 0xFF909090);
        }

        String[] labels = {"样式", "颜色和透明度", "轮廓", "粗细(px)", "中心点", "点大小",
                           "长度(px)", "间隙(px)", "参考高度", "T形准星", "启用准星", "隐藏原版准星",
                           "关闭其它准星模组", "导入", "分享码"};
        int rowsTop = (dense ? 36 : PREVIEW_H + 8) + 4;
        int ly = rowsTop + 5 - scrollOffset();
        for (int i = 0; i < labels.length; i++) {
            if (ly >= rowsTop - 2 && ly + 9 <= height - 34) {
                ctx.drawTextWithShadow(this.textRenderer, Text.literal(labels[i]), left + 4, ly, 0xFFC8C8C8);
            }
            ly += ROW_H;
        }

        if (!statusMsg.isEmpty()) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(statusMsg),
                    left + 4, height - 46, 0xFF88FF88);
        }

        renderScrollbar(ctx);
    }

    /** 数值格式化：整数补一位小数，其余两位 */
    static String fmtNum(float v) {
        if (Math.abs(v - Math.round(v)) < 0.001f) return String.format("%.1f", v);
        return String.format("%.2f", v);
    }

    /** 创建配对的数字输入框 */
    private net.minecraft.client.gui.widget.TextFieldWidget numField(int x, int y, float init) {
        net.minecraft.client.gui.widget.TextFieldWidget f =
                new net.minecraft.client.gui.widget.TextFieldWidget(this.textRenderer, x, y, NUM_W, CTRL_H, Text.empty());
        f.setMaxLength(8);
        f.setText(fmtNum(init));
        return f;
    }

    /** 参考高度候选（0 = 关闭换算，按 GUI 像素画，旧行为） */
    private static final int[] REF_HEIGHTS = {960, 1080, 1200, 1440, 2160, 720, 0};

    static String refHeightLabel(CrosshairConfig cfg) {
        return cfg.refHeight > 0 ? ("参考高度 " + cfg.refHeight + "px") : "参考高度 关闭(GUI)";
    }

    static int nextRefHeight(int cur) {
        for (int i = 0; i < REF_HEIGHTS.length; i++) {
            if (REF_HEIGHTS[i] == cur) return REF_HEIGHTS[(i + 1) % REF_HEIGHTS.length];
        }
        return 1080;
    }

    /** 浮点滑条：按 step 量化；右侧可绑定输入框做精确输入 */
    private static class FloatSlider extends SliderWidget {
        private final String label;
        private final float min, max, step;
        private final FloatCB cb;
        private net.minecraft.client.gui.widget.TextFieldWidget field;

        FloatSlider(int x, int y, int w, int h, String label, float min, float max, float cur, float step, FloatCB cb) {
            super(x, y, w, h, Text.empty(), (cur - min) / Math.max(0.0001f, max - min));
            this.label = label;
            this.min = min;
            this.max = max;
            this.step = step;
            this.cb = cb;
            updateMessage();
        }

        void bindField(net.minecraft.client.gui.widget.TextFieldWidget f) {
            this.field = f;
            f.setText(fmtNum(value()));
        }

        float value() {
            float raw = min + (float) this.value * (max - min);
            float q = Math.round(raw / step) * step;
            if (q < min) q = min;
            if (q > max) q = max;
            return q;
        }

        void setFromField(float v) {
            if (v < min) v = min;
            if (v > max) v = max;
            float ratio = (v - min) / Math.max(0.0001f, max - min);
            this.setValue(ratio);
            updateMessage();
            cb.accept(v);
        }

        @Override
        protected void updateMessage() {
            setMessage(Text.literal(String.format("%s: %s", label, fmtNum(value()))));
        }

        @Override
        protected void applyValue() {
            float v = value();
            cb.accept(v);
            if (field != null && !field.isFocused()) field.setText(fmtNum(v));
        }
    }

    private static String styleName(int s) {
        if (s == 0) return "静态十字";
        if (s == 1) return "静态点";
        if (s == 2) return "动态十字";
        if (s == 3) return "动态点";
        if (s == 4) return "空心方块";
        return "静态十字";
    }

    private static String outlineName(int m) {
        if (m == 0) return "无轮廓";
        if (m == 1) return "轮廓";
        if (m == 2) return "阴影";
        return "无轮廓";
    }

    private static final int[] COLORS = {
            0xFF00FF00, 0xFFFFFFFF, 0xFFFF0000, 0xFF00FFFF,
            0xFFFFFF00, 0xFFFF00FF, 0xFFFF8800, 0xFF88FF88
    };
    private static final String[] COLOR_NAMES = {"绿", "白", "红", "青", "黄", "品红", "橙", "淡绿"};

    private static String colorName(int c) {
        for (int i = 0; i < COLORS.length; i++) if (COLORS[i] == c) return COLOR_NAMES[i];
        return "自定义";
    }

    private static int nextColor(int cur) {
        for (int i = 0; i < COLORS.length; i++) if (COLORS[i] == cur) return COLORS[(i + 1) % COLORS.length];
        return COLORS[0];
    }

    @Override
    public boolean shouldPause() { return false; }

    private interface IntCB {
        void accept(int v);
    }

    private interface FloatCB {
        void accept(float v);
    }


    private static class IntSlider extends SliderWidget {
        private final String label;
        private final int min, max;
        private final IntCB cb;

        IntSlider(int x, int y, int w, int h, String label, int min, int max, int cur, IntCB cb) {
            super(x, y, w, h, Text.empty(), (double) (cur - min) / Math.max(1, max - min));
            this.label = label;
            this.min = min;
            this.max = max;
            this.cb = cb;
            updateMessage();
        }

        private int value() {
            return min + (int) Math.round(this.value * (max - min));
        }

        @Override
        protected void updateMessage() {
            setMessage(Text.literal(String.format("%s: %d", label, value())));
        }

        @Override
        protected void applyValue() {
            cb.accept(value());
        }
    }
}
