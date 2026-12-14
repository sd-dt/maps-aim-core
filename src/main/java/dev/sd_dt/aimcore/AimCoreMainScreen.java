package dev.sd_dt.aimcore;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** 瞄准大师主界面：顶部一行功能按钮 + 瞄准计时区块。 */
public class AimCoreMainScreen extends Screen {

    private static final int MAX_CONTENT_WIDTH = 420;
    private static final int BTN_H = 20;
    private static final int ROW_H = 24;

    private final Screen parent;

    private int contentWidth;
    private int left;
    /** 最后一个按钮的底部，用来把下面的信息面板排开 */
    private int lastButtonBottom = 0;

    public AimCoreMainScreen(Screen parent) {
        super(Text.literal("瞄准大师"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        contentWidth = Math.min(MAX_CONTENT_WIDTH, Math.max(160, width - 16));
        left = (width - contentWidth) / 2;

        int gap = 6;
        int bw = (contentWidth - gap) / 2;
        int y = 40;

        // 顶部一行的两个功能按钮
        addDrawableChild(ButtonWidget.builder(Text.literal("准星调整"),
                ignored -> {
                    if (client != null) client.setScreen(new CrosshairConfigScreen(this));
                }
        ).position(left, y).size(bw, BTN_H).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("灵敏度调整"),
                ignored -> {
                    if (client != null) client.setScreen(new SensitivityScreen(this));
                }
        ).position(left + bw + gap, y).size(bw, BTN_H).build());

        // 瞄准大师
        y += ROW_H;
        addDrawableChild(ButtonWidget.builder(
                Text.literal("瞄准大师: " + (CrosshairConfig.get().aimMode ? "开" : "关")),
                ignored -> {
                    if (client != null) client.setScreen(new AimMasterScreen(this));
                }
        ).position(left, y).size(contentWidth, BTN_H).build());

        // CS 移动入口
        y += ROW_H;
        addDrawableChild(ButtonWidget.builder(
                Text.literal("CS 移动: " + (CrosshairConfig.get().csMovement ? "开" : "关")),
                ignored -> {
                    if (client != null) client.setScreen(new CsMovementScreen(this));
                }
        ).position(left, y).size(contentWidth, BTN_H).build());

        // 瞄准计时入口（占满一行）
        y += ROW_H;
        addDrawableChild(ButtonWidget.builder(
                Text.literal("瞄准计时: " + (CrosshairConfig.get().aimTimerEnabled ? "开" : "关")),
                ignored -> {
                    if (client != null) client.setScreen(new AimTimerScreen(this));
                }
        ).position(left, y).size(contentWidth, BTN_H).build());
        lastButtonBottom = y + BTN_H;

        // 底部完成
        int footerY = height - 24;
        int fw = Math.max(60, Math.min(100, contentWidth / 3));
        int fx = (width - fw) / 2;
        addDrawableChild(ButtonWidget.builder(Text.literal("完成"),
                ignored -> {
                    if (client != null) client.setScreen(parent);
                }
        ).position(fx, footerY).size(fw, BTN_H).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);

        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 14, 0xFFE8E8E8);

        // 瞄准计时区块（预留）
        int bx1 = left;
        int bx2 = left + contentWidth;
        // 面板必须排在最后一个按钮下方；之前写死 76，直接压在按钮上
        int by1 = Math.max(24, lastButtonBottom + 8);
        int by2 = Math.min(height - 36, by1 + 118);
        if (by2 - by1 < 30) return;   // 窗口太矮就干脆不画，避免和底部按钮打架

        ctx.fill(bx1, by1, bx2, by2, 0x50101010);
        ctx.fill(bx1, by1, bx2, by1 + 1, 0x80505050);
        ctx.fill(bx1, by2 - 1, bx2, by2, 0x80505050);
        ctx.fill(bx1, by1, bx1 + 1, by2, 0x80505050);
        ctx.fill(bx2 - 1, by1, bx2, by2, 0x80505050);

        CrosshairConfig cfg = CrosshairConfig.get();
        ctx.drawTextWithShadow(this.textRenderer, Text.literal("瞄准计时"), bx1 + 8, by1 + 6, 0xFFC8C8C8);
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal(cfg.aimTimerEnabled ? "已启用" : "未启用"),
                bx1 + 8, by1 + 22, cfg.aimTimerEnabled ? 0xFF22E0FF : 0xFF707070);
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal("白名单 " + AimTimerHud.whitelistSize() + " 条"),
                bx1 + 8, by1 + 38, 0xFFAAAAAA);
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal("已记录 " + AimTimerHud.recordCount() + " 条成绩"),
                bx1 + 8, by1 + 53, 0xFFAAAAAA);
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal("准星对准白名单生物则开始计时，松开后保留 1.5 秒"),
                bx1 + 8, by1 + 72, 0xFF808080);
    }

    @Override
    public boolean shouldPause() { return false; }
}
