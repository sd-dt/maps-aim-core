package dev.sd_dt.aimcore;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/**
 * 瞄准计时设置：开关、音效、白名单管理。
 * 白名单可以直接「添加当前准星指向的生物」，不用手抄 id。
 */
public class AimTimerScreen extends Screen {

    private static final int MAX_CONTENT_WIDTH = 420;
    private static final int ROW_H = 24;
    private static final int CTRL_H = 20;

    private final Screen parent;
    private final CrosshairConfig cfg = CrosshairConfig.get();

    private int contentWidth;
    private int left;
    private String status = "";

    public AimTimerScreen(Screen parent) {
        super(Text.literal("瞄准计时"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        contentWidth = Math.min(MAX_CONTENT_WIDTH, Math.max(200, width - 16));
        left = (width - contentWidth) / 2;
        int y = 40;

        // 启用
        addDrawableChild(ButtonWidget.builder(
                Text.literal("启用瞄准计时: " + (cfg.aimTimerEnabled ? "开" : "关")), b -> {
                    cfg.aimTimerEnabled = !cfg.aimTimerEnabled;
                    cfg.save();
                    clearAndInit();
                }).position(left, y).size(contentWidth, CTRL_H).build());
        y += ROW_H;

        // 音效
        addDrawableChild(ButtonWidget.builder(
                Text.literal("计时音效: " + (cfg.aimTimerSound ? "开" : "关")), b -> {
                    cfg.aimTimerSound = !cfg.aimTimerSound;
                    cfg.save();
                    clearAndInit();
                }).position(left, y).size(contentWidth, CTRL_H).build());
        y += ROW_H;

        // 添加当前瞄准的生物
        int halfW = (contentWidth - 6) / 2;
        addDrawableChild(ButtonWidget.builder(Text.literal("添加当前瞄准的生物"), b -> {
            String added = AimTimerHud.addAimedTypeToWhitelist();
            if (added == null) {
                status = "准星没有指向生物（先进游戏对着目标站一下）";
            } else {
                status = "已加入: " + added;
            }
            clearAndInit();
        }).position(left, y).size(halfW, CTRL_H).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("清空白名单"), b -> {
            cfg.aimTimerEntities.clear();
            cfg.save();
            status = "白名单已清空";
            clearAndInit();
        }).position(left + halfW + 6, y).size(halfW, CTRL_H).build());
        y += ROW_H;

        // 手动添加：支持中文名 / 关键词 / 玩家名 / 实体编号 / 完整 id
        int addW = 56;
        int tfW = contentWidth - addW - 6;
        net.minecraft.client.gui.widget.TextFieldWidget input =
                new net.minecraft.client.gui.widget.TextFieldWidget(
                        this.textRenderer, left, y, tfW, CTRL_H, Text.literal("实体名"));
        input.setMaxLength(64);
        input.setText("");
        addDrawableChild(input);
        addDrawableChild(ButtonWidget.builder(Text.literal("添加"), b -> {
            status = AimTimerHud.addEntry(input.getText());
            clearAndInit();
        }).position(left + tfW + 6, y).size(addW, CTRL_H).build());
        y += ROW_H;

        // 逐条编辑白名单
        addDrawableChild(ButtonWidget.builder(
                Text.literal("编辑白名单（" + AimTimerHud.whitelistSize() + " 条：增删改）..."), b -> {
                    if (this.client != null) this.client.setScreen(new WhitelistScreen(this));
                }).position(left, y).size(contentWidth, CTRL_H).build());
        y += ROW_H;

        // 清空成绩记录
        addDrawableChild(ButtonWidget.builder(Text.literal("清空成绩记录"), b -> {
            AimTimerHud.clearRecords();
            status = "成绩记录已清空";
            clearAndInit();
        }).position(left, y).size(contentWidth, CTRL_H).build());
        y += ROW_H;

        // HUD 位置微调：四个方向的按钮，10 像素一步
        // 用箭头而不是 +/-：屏幕上 Y 向下增长，用符号容易搞反（用户报过「按 - 反而往上」）
        int qw = (contentWidth - 18) / 4;
        int[] dx = {-10, 10, 0, 0};
        int[] dy = {0, 0, -10, 10};
        String[] cap = {"← 左移", "→ 右移", "↑ 上移", "↓ 下移"};
        for (int i = 0; i < 4; i++) {
            final int ddx = dx[i];
            final int ddy = dy[i];
            addDrawableChild(ButtonWidget.builder(Text.literal(cap[i]), b -> {
                cfg.aimTimerHudX = cfg.aimTimerHudX + ddx;
                cfg.aimTimerHudY = cfg.aimTimerHudY + ddy;
                cfg.save();
                clearAndInit();
            }).position(left + i * (qw + 6), y).size(qw, CTRL_H).build());
        }
        y += ROW_H;

        // 返回
        addDrawableChild(ButtonWidget.builder(Text.literal("返回"), b -> {
            if (this.client != null) this.client.setScreen(parent);
        }).position(left + contentWidth / 2 - 75, height - 28).size(150, CTRL_H).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);

        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 14, 0xFFFFFFFF);

        // 调 HUD 位置时能直接看到效果（游戏内 HUD 在开界面时是隐藏的）
        AimTimerHud.renderPreview(ctx, this.client);

        int y = 40 + ROW_H * 7 + 8;
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal("白名单: " + AimTimerHud.whitelistSize() + " 条"), left, y, 0xFFAAAAAA);
        y += 12;
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal("已记录: " + AimTimerHud.recordCount() + " 条成绩"), left, y, 0xFFAAAAAA);
        y += 12;
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal(String.format("HUD 偏移: X=%d Y=%d", cfg.aimTimerHudX, cfg.aimTimerHudY)),
                left, y, 0xFF888888);
        y += 12;

        // 当前瞄准的类型
        String aimed = "无";
        if (AimTimerHud.lastAimedType != null) {
            var id = net.minecraft.registry.Registries.ENTITY_TYPE.getId(AimTimerHud.lastAimedType);
            aimed = (id == null ? "?" : id.toString())
                    + " (" + AimTimerHud.typeDisplayName(AimTimerHud.lastAimedType) + ")";
        }
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal("准星指向: " + aimed), left, y, 0xFF22E0FF);
        y += 16;

        if (!status.isEmpty()) {
            for (String line : wrap(status, 46)) {
                ctx.drawTextWithShadow(this.textRenderer, Text.literal(line), left, y, 0xFFDDDDDD);
                y += 11;
            }
        }

        // 白名单概览（逐条增删改去「编辑白名单」界面里做）
        y += 4;
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal("—— 白名单概览（编辑请点上面的按钮）——"), left, y, 0xFF888888);
        y += 12;
        var all = AimTimerHud.entries();
        int shown = 0;
        int maxLines = Math.max(0, (height - 10 - y) / 10);
        for (String s : all) {
            if (shown >= maxLines) break;
            ctx.drawTextWithShadow(this.textRenderer,
                    Text.literal("  " + AimTimerHud.entryLabel(s)), left, y, 0xFFBBBBBB);
            y += 10;
            shown++;
        }
        if (all.size() > shown && shown < maxLines) {
            ctx.drawTextWithShadow(this.textRenderer,
                    Text.literal("  ... 共 " + all.size() + " 条"), left, y, 0xFF777777);
        }
    }

    private static String[] wrap(String s, int per) {
        if (s == null || s.isEmpty()) return new String[0];
        int n = (s.length() + per - 1) / per;
        String[] out = new String[n];
        for (int i = 0; i < n; i++) {
            out[i] = s.substring(i * per, Math.min(s.length(), (i + 1) * per));
        }
        return out;
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void close() {
        if (this.client != null) this.client.setScreen(parent);
    }
}
