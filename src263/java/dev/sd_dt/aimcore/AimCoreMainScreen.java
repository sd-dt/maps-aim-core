package dev.sd_dt.aimcore;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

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
        super(Component.literal("瞄准大师"));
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
        addRenderableWidget(Button.builder(Component.literal("准星调整"),
                ignored -> {
                    if (minecraft != null) minecraft.setScreenAndShow(new CrosshairConfigScreen(this));
                }
        ).pos(left, y).size(bw, BTN_H).build());

        addRenderableWidget(Button.builder(Component.literal("灵敏度调整"),
                ignored -> {
                    if (minecraft != null) minecraft.setScreenAndShow(new SensitivityScreen(this));
                }
        ).pos(left + bw + gap, y).size(bw, BTN_H).build());

        // 瞄准大师
        y += ROW_H;
        addRenderableWidget(Button.builder(
                Component.literal("瞄准大师: " + (CrosshairConfig.get().aimMode ? "开" : "关")),
                ignored -> {
                    if (minecraft != null) minecraft.setScreenAndShow(new AimMasterScreen(this));
                }
        ).pos(left, y).size(contentWidth, BTN_H).build());

        // CS 移动入口
        y += ROW_H;
        addRenderableWidget(Button.builder(
                Component.literal("CS 移动: " + (CrosshairConfig.get().csMovement ? "开" : "关")),
                ignored -> {
                    if (minecraft != null) minecraft.setScreenAndShow(new CsMovementScreen(this));
                }
        ).pos(left, y).size(contentWidth, BTN_H).build());

        // 瞄准计时入口（占满一行）
        y += ROW_H;
        addRenderableWidget(Button.builder(
                Component.literal("瞄准计时: " + (CrosshairConfig.get().aimTimerEnabled ? "开" : "关")),
                ignored -> {
                    if (minecraft != null) minecraft.setScreenAndShow(new AimTimerScreen(this));
                }
        ).pos(left, y).size(contentWidth, BTN_H).build());
        lastButtonBottom = y + BTN_H;

        // 底部完成
        int footerY = height - 24;
        int fw = Math.max(60, Math.min(100, contentWidth / 3));
        int fx = (width - fw) / 2;
        addRenderableWidget(Button.builder(Component.literal("完成"),
                ignored -> {
                    if (minecraft != null) minecraft.setScreenAndShow(parent);
                }
        ).pos(fx, footerY).size(fw, BTN_H).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);

        ctx.centeredText(this.font, this.title, this.width / 2, 14, 0xFFE8E8E8);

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
        ctx.text(this.font, Component.literal("瞄准计时"), bx1 + 8, by1 + 6, 0xFFC8C8C8);
        ctx.text(this.font,
                Component.literal(cfg.aimTimerEnabled ? "已启用" : "未启用"),
                bx1 + 8, by1 + 22, cfg.aimTimerEnabled ? 0xFF22E0FF : 0xFF707070);
        ctx.text(this.font,
                Component.literal("白名单 " + AimTimerHud.whitelistSize() + " 条"),
                bx1 + 8, by1 + 38, 0xFFAAAAAA);
        ctx.text(this.font,
                Component.literal("已记录 " + AimTimerHud.recordCount() + " 条成绩"),
                bx1 + 8, by1 + 53, 0xFFAAAAAA);
        ctx.text(this.font,
                Component.literal("准星对准白名单生物则开始计时，松开后保留 1.5 秒"),
                bx1 + 8, by1 + 72, 0xFF808080);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
