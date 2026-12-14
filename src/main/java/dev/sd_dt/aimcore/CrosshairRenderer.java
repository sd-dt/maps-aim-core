package dev.sd_dt.aimcore;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.client.network.ClientPlayerEntity;
import org.joml.Matrix3x2fStack;

public final class CrosshairRenderer {

    private CrosshairRenderer() {}

    /** 如果外部（HudRenderCallback）已接管渲染，mixin 就不再画，避免双份 */
    public static volatile boolean externalHook = false;


    /** 游戏内渲染入口 */
    private static long lastRenderNanos = 0L;

    public static void render(DrawContext ctx) {
        handleKey();

        CrosshairConfig cfg = CrosshairConfig.get();
        if (!cfg.enabled) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden) return;
        if (mc.getDebugHud().shouldShowDebugHud()) return;

        int cx = ctx.getScaledWindowWidth() / 2;
        int cy = ctx.getScaledWindowHeight() / 2;

        // 只有「动态十字(2) / 动态点(3)」才扩散；静态样式一律不动。
        // 之前写成 style>=2 || dynamicSpread，导致 static 样式配合残留的
        // dynamicSpread=true 也会一直抖动。
        boolean dynamic = (cfg.style == 2 || cfg.style == 3);
        float target = dynamic ? spreadTarget : 0f;   // 由 tickInject 每 tick 更新

        // 基于时间的指数插值：与帧率无关，扩张快收缩慢，接近 CS 手感
        long now = System.nanoTime();
        float dt = (lastRenderNanos == 0L)
                ? 0.016f
                : Math.min(0.10f, (now - lastRenderNanos) / 1_000_000_000f);
        lastRenderNanos = now;

        float cur = cfg.getCurrentSpread();
        // 扩张稍快、收缩更快：停下后应立刻回到最小准星
        float speed = (target > cur) ? 26f : 42f;
        float k = 1f - (float) Math.exp(-speed * dt);
        cur += (target - cur) * k;
        if (Math.abs(target - cur) < 0.02f) cur = target;
        cfg.setCurrentSpread(cur);

        drawAt(ctx, cx, cy, cfg, cur * cfg.spreadScale);

        // CS 移动开启时给出实时水平速度，调参时不用瞎猜
        if (cfg.csMovement && mc.player != null) {
            try {
                double sps = CsMovement.horizontalSpeed(mc.player) * 20.0;
                ctx.drawTextWithShadow(mc.textRenderer,
                        Text.literal(String.format("速度 %.2f 格/秒", sps)),
                        6, ctx.getScaledWindowHeight() - 12, 0xFF7FD7FF);
            } catch (Throwable ignored) {}
        }
    }

    /**
     * CS 原版尺寸模型：length / thickness / gap / dotSize 的单位是「CS 像素」，
     * 即在 cfg.refHeight 那套分辨率下的物理像素。CS2 换分辨率时按
     * cl_crosshair_screen_height 等比缩放（960 下 2px → 1440 下 3px），
     * 所以这里先换算成当前屏幕的物理像素，再把绘制矩阵放大到 1/GUI 缩放，
     * 全程用物理像素坐标画线。否则 GUI scale=3 时最细一根线就占 3 物理像素，
     * donk 那种「2px 线 + 1px 缝隙」的准星会被撑大一倍以上。
     * refHeight &lt;= 0 时退回旧语义（数值 = GUI 像素），老配置行为不变。
     */
    public static void drawAt(DrawContext ctx, int cx, int cy, CrosshairConfig cfg, float extraGap) {
        MinecraftClient mc = MinecraftClient.getInstance();
        int gui = 1;
        float k;
        if (mc != null && mc.getWindow() != null) {
            gui = Math.max(1, mc.getWindow().getScaleFactor());
            float ph = mc.getWindow().getHeight();
            k = cfg.refHeight > 0 ? ph / (float) cfg.refHeight : (float) gui;
        } else {
            k = 1f;
        }
        if (!(k > 0.01f)) k = Math.max(1f, gui);

        float gapF = (cfg.gap + Math.max(0f, extraGap)) * k;
        float lenF = cfg.length * k;
        float thickF = Math.max(0.1f, cfg.thickness * k);

        int col = cfg.effectiveColor();
        int outA = ((cfg.alpha & 0xFF) * 170 / 255) << 24;
        int outCol = outA;

        int om = cfg.outlineMode;
        int ow = cfg.outlineWidth > 0 ? cfg.outlineWidth : 1;   // 轮廓宽度 = 物理像素
        boolean outline = (om == 1);
        boolean shadow = (om == 2);

        boolean drawCross = (cfg.style == 0 || cfg.style == 2);
        boolean drawDot = cfg.dot || cfg.style == 1 || cfg.style == 3;
        boolean drawSquare = (cfg.style == 4);

        // ---- 整数化到物理像素 ----
        // CS 自己也是把准星尺寸取整到物理像素再画的，所以这里取整而不是保留小数。
        // 线宽强制奇数并让中心落在整像素上：偶数宽配半个像素的中心，四臂必然有一侧偏半像素
        // （CS 自己也有这个「准星不居中」的老问题），强制奇数才是唯一能严格对称的做法。
        int thickI = Math.max(1, Math.round(thickF));
        if ((thickI & 1) == 0) thickI += 1;
        int gapI = Math.max(0, Math.round(gapF));
        int lenI = Math.round(lenF);
        boolean hasArms = cfg.length > 0.01f;
        if (hasArms && lenI < 1) lenI = 1;

        // 中心吸附到整物理像素：MC 的 (cx, cy) 是像素左上角，几何中心在 cx+0.5
        int icx = Math.round((cx + 0.5f) * gui);
        int icy = Math.round((cy + 0.5f) * gui);

        int half = thickI / 2;
        int vx0 = icx - half;
        int vx1 = icx + half + 1;
        int hy0 = icy - half;
        int hy1 = icy + half + 1;

        Matrix3x2fStack ms = ctx.getMatrices();
        ms.pushMatrix();
        ms.scale(1f / gui, 1f / gui);
        try {
            if (drawCross && hasArms) {
                // 四臂以内缘为基准向外延伸：上下、左右各自到中心像素的距离相同
                int upY1 = icy - gapI;
                int upY0 = upY1 - lenI;
                int dnY0 = icy + 1 + gapI;
                int dnY1 = dnY0 + lenI;
                int lfX1 = icx - gapI;
                int lfX0 = lfX1 - lenI;
                int rtX0 = icx + 1 + gapI;
                int rtX1 = rtX0 + lenI;

            int[][] bars = new int[4][];
            bars[0] = new int[]{vx0, upY0, vx1, upY1};   // 上
            bars[1] = new int[]{vx0, dnY0, vx1, dnY1};   // 下
            bars[2] = new int[]{lfX0, hy0, lfX1, hy1};   // 左
            bars[3] = new int[]{rtX0, hy0, rtX1, hy1};   // 右
            boolean[] draw = {!cfg.tShape, true, true, true};

            if (outline) {
                for (int i = 0; i < 4; i++) {
                    if (!draw[i]) continue;
                    int[] b = bars[i];
                    ctx.fill(b[0] - ow, b[1] - ow, b[2] + ow, b[3] + ow, outCol);
                }
            } else if (shadow) {
                for (int i = 0; i < 4; i++) {
                    if (!draw[i]) continue;
                    int[] b = bars[i];
                    ctx.fill(b[0] + 1, b[1] + 1, b[2] + 1, b[3] + 1, outCol);
                }
            }

            for (int i = 0; i < 4; i++) {
                if (!draw[i]) continue;
                int[] b = bars[i];
                if (b[2] > b[0] && b[3] > b[1]) {
                    ctx.fill(b[0], b[1], b[2], b[3], col);
                }
            }
        }

        if (drawSquare) {
            int h = Math.max(1, gapI + lenI);
            int th = thickI;
            ctx.fill(icx - h, icy - h, icx + h + 1, icy - h + th, col);           // 上
            ctx.fill(icx - h, icy + h + 1 - th, icx + h + 1, icy + h + 1, col);   // 下
            ctx.fill(icx - h, icy - h, icx - h + th, icy + h + 1, col);           // 左
            ctx.fill(icx + h + 1 - th, icy - h, icx + h + 1, icy + h + 1, col);   // 右
        }

        if (drawDot) {
            // 动态点：随扩散变大；尺寸同样取整到物理像素，强制奇数使点居中在中心像素上
            int ds2 = Math.max(1, Math.round((cfg.dotSize + Math.max(0f, extraGap)) * k));
            if ((ds2 & 1) == 0) ds2 += 1;
            int halfD = ds2 / 2;
            int dx0 = icx - halfD;
            int dy0 = icy - halfD;
            if (outline) ctx.fill(dx0 - ow, dy0 - ow, dx0 + ds2 + ow, dy0 + ds2 + ow, outCol);
            if (shadow) ctx.fill(dx0 + 1, dy0 + 1, dx0 + ds2 + 1, dy0 + ds2 + 1, outCol);
            ctx.fill(dx0, dy0, dx0 + ds2, dy0 + ds2, col);
        }
        } finally {
            ms.popMatrix();
        }
    }

    // ---- 动态扩散：速度直接取自 getVelocity()，见 computeSpread ----

    /** CS 的「精确区」判定：水平速度 ≤ 武器最高速的 34% 即视为静止精度
     *  （CS2 社区/统计工具通用的 34% 阈值；34% × AK 最高速 250 hu/s ≈ 85 hu/s）。 */
    private static final double ACCURATE_RATIO = 0.34;
    /** 疾跑终端水平速度（格/tick）= 0.13 × 2.383 ≈ 250 hu/s，作为归一化基准 */
    private static final double MAX_SPEED = 0.3036;

    /**
     * 返回「扩散量」。
     * 直接读 getVelocity()（格/tick）而不是每帧位移：位移按帧取样，帧率高的时候抖，
     * 而速度是本模组移动模型的输出，准星和运动逻辑因此严格同步。
     * 与 CS 的关系：动态准星 = 移动误差，速度落到 34% 以内就该回到最小 ——
     * 这既是「急停之后准星立刻收缩」的成因，也是急停唯一有意义的用途（精度重置）。
     */
    public static float computeSpread(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        if (p == null) return 0f;

        double vx = p.getVelocity().x;
        double vz = p.getVelocity().z;
        double spd = Math.sqrt(vx * vx + vz * vz);

        // 蹲下：动态准星强制保持最小（等同站立静止），衰减在 tickInject 里用原来的平滑器走完
        if (p.isSneaking()) return 0f;

        double ratio = spd / MAX_SPEED;
        // CS 的动态准星在「射击」时也会张开（cl_crosshair_recoil / dynamic 收放），
        // 所以 attacking 不能在精确区里被吞掉 —— 站着不动开枪，准星也要动。
        float moving = (ratio <= ACCURATE_RATIO) ? 0f
                : (float) Math.min((ratio - ACCURATE_RATIO) / (1.0 - ACCURATE_RATIO) * 6.0, 6.0);
        float airborne = p.isOnGround() ? 0f : 1.5f;
        float attacking = mc.options.attackKey.isPressed() ? 1.2f : 0f;

        return moving + airborne + attacking;
    }

    // ---- 反射给「鼠标设置」界面注入两个按钮（mixin 在本环境不可靠）----
    // 保存已注入的屏幕与按钮引用，用于「存在性检查」而不是「一次性标记」
    private static Object patchedScreen = null;
    private static Object patchedBtnA = null;
    private static Object patchedBtnB = null;

// ---- GLFW 直接读鼠标，绕过 MC widget 分发 ----
    private static boolean prevLeftBtn = false;

    private static boolean hitWidget(ButtonWidget w, double gx, double gy) {
        return w.active && w.visible
                && gx >= w.getX() && gy >= w.getY()
                && gx < w.getX() + w.getWidth()
                && gy < w.getY() + w.getHeight();
    }

    private static void pollManualClick() {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            net.minecraft.client.gui.screen.Screen cur = mc.currentScreen;
            if (cur == null) { prevLeftBtn = false; return; }

            long win = mc.getWindow().getHandle();
            boolean left = org.lwjgl.glfw.GLFW.glfwGetMouseButton(win,
                    org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
            boolean edge = left && !prevLeftBtn;
            prevLeftBtn = left;
            if (!edge) return;

            double[] xp = new double[1];
            double[] yp = new double[1];
            org.lwjgl.glfw.GLFW.glfwGetCursorPos(win, xp, yp);
            double scale = mc.getWindow().getScaleFactor();
            if (scale <= 0) scale = 1;
            double gx = xp[0] / scale;
            double gy = yp[0] / scale;

            if (cur instanceof CrosshairConfigScreen) {
                ((CrosshairConfigScreen) cur).handleManualClick(gx, gy);
                return;
            }

            // 鼠标设置界面：手动命中我注入的两个按钮
            if (patchedScreen == cur && patchedBtnA instanceof ButtonWidget) {
                if (hitWidget((ButtonWidget) patchedBtnA, gx, gy)) {
                    System.out.println("[aimcore] MANUAL hit btnA(准星调整)");
                    ((ButtonWidget) patchedBtnA).onPress(null);
                    return;
                }
                if (patchedBtnB instanceof ButtonWidget
                        && hitWidget((ButtonWidget) patchedBtnB, gx, gy)) {
                    System.out.println("[aimcore] MANUAL hit btnB(灵敏度调整)");
                    ((ButtonWidget) patchedBtnB).onPress(null);
                    return;
                }
            }
        } catch (Throwable ignored) {}
    }

    private static boolean sensApplied = false;

    /** 启动后第一次 tick 套用灵敏度：onInitializeClient 阶段 MinecraftClient 还没就绪 */
    private static void applySensitivityOnce() {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc == null || mc.options == null) { sensApplied = false; return; }
            CrosshairConfig cfg = CrosshairConfig.get();
            double mcSens = SensitivityCalc.toMinecraft(cfg.sensGroup, cfg.sensValue);
            mc.options.getMouseSensitivity().setValue(mcSens);
            mc.options.write();
            System.out.println(String.format(
                    "[aimcore] 已套用灵敏度 %.3f（%s 值=%.2f DPI=%d）",
                    mcSens, SensitivityCalc.groupName(cfg.sensGroup), cfg.sensValue, cfg.sensDpi));
        } catch (Throwable t) {
            System.out.println(String.format("[aimcore] apply sensitivity failed: %s", String.valueOf(t)));
        }
    }

    /** 扩散目标值。只在 tick 中更新 —— 玩家坐标只在 tick 变化（20 次/秒），
     *  在 render（60-120 次/秒）里读会出现「有的帧位移 0、有的帧整段位移」的跳变，
     *  那正是高频抖动的来源。 */
    private static float spreadTarget = 0f;

    public static void tickInject() {
        // 点击统一由 CrosshairConfigScreen.mouseClicked 分发，
        // 这里若再轮询 GLFW 会造成「点一次跳好几格」的重复触发
        if (!sensApplied) {
            sensApplied = true;
            applySensitivityOnce();
        }

        try { AimTimerHud.tickPersistence(); } catch (Throwable ignored) {}
        try { AimTimerHud.tickCache(MinecraftClient.getInstance()); } catch (Throwable ignored) {}
        try { CsMovement.tick(MinecraftClient.getInstance()); } catch (Throwable ignored) {}

        // 每 tick 更新一次扩散目标：先算原始速度，再做一次 EMA 平滑
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null && mc.player != null) {
                CrosshairConfig cfg = CrosshairConfig.get();
                boolean dynamic = (cfg.style == 2 || cfg.style == 3);
                float raw = dynamic ? computeSpread(mc) : 0f;
                // 收缩快、张开慢：急停时准星要在 ~2 tick 内收到最小，
                // 所以收缩用 0.85 权重（1 tick 剩 15%、2 tick 剩 2%），张开仍用 0.55 平滑。
                float keep = (raw < spreadTarget) ? 0.15f : 0.45f;
                spreadTarget = spreadTarget * keep + raw * (1f - keep);
                float snap = (raw < 0.02f) ? 0.06f : 0.03f;
                if (Math.abs(spreadTarget - raw) < snap) spreadTarget = raw;
            }
        } catch (Throwable ignored) {}
    }

    private static boolean prevShiftState = false;

    private static void handleKey() {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            long win = mc.getWindow().getHandle();
            boolean shiftDown = org.lwjgl.glfw.GLFW.glfwGetKey(win, org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
            if (shiftDown && !prevShiftState && mc.currentScreen == null) {
                boolean ctrl = org.lwjgl.glfw.GLFW.glfwGetKey(win, org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_CONTROL) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
                if (ctrl) mc.setScreen(new CrosshairConfigScreen(null));
            }
            prevShiftState = shiftDown;

            // 打开界面：走可改键位（默认还是 F8，但能在「按键设置」里被键位模组改掉）
            if (AimCoreKeys.consumeOpenPressed(mc)) {
                mc.setScreen(new AimCoreMainScreen(null));
            }
        } catch (Throwable ignored) {}
    }
}
