package dev.sd_dt.aimcore;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class CrosshairConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance()
            .getConfigDir().resolve("aimcore.json");

    private static CrosshairConfig INSTANCE;

    // ---- 开关 ----
    public boolean enabled = true;
    public boolean replaceVanilla = true;

    // ---- 形状 ----
    /** 0=静态十字 1=静态点 2=动态十字 3=动态点 */
    public int style = 0;
    /** T 形准星（右侧不画线） */
    public boolean tShape = false;
    /** 中心点开关 */
    public boolean dot = false;
    /** 轮廓模式 0=无 1=轮廓 2=阴影 */
    public int outlineMode = 1;
    /** 是否隐藏 Minecraft 原版准星 */
    public boolean hideVanilla = true;
    /** 启动时自动关闭其它准星模组（如 DynamicCrosshair） */
    public boolean autoDisableOthers = true;
    /** 灵敏度换算：游戏组索引（见 SensitivityCalc.GROUPS） */
    public int sensGroup = 0;
    /** 原游戏内的灵敏度（0.01 - 200） */
    public float sensValue = 2.0f;
    /** 鼠标 DPI */
    public int sensDpi = 800;

    // ---- 尺寸 ----
    // 单位 = 「CS 像素」：CS2 的 cl_crosshair_length / gap / thickness 在 2026-09 之后
    // 直接就是物理像素（donk：length 2 / thickness 2 / gap 1，screen_height 960），
    // 换分辨率时按 cl_crosshair_screen_height 等比缩放。所以这里存 CS 像素，
    // 渲染时再按 refHeight → 当前物理高度换算（见 CrosshairRenderer.drawAt）。
    public float length = 2f;   // 每条线的长度（CS 像素）
    public float thickness = 2f;  // 线宽（CS 像素，可为小数）
    public float gap = 1f;      // 中心间隙（CS 像素）
    public float dotSize = 2f;  // 圆点边长（CS 像素）
    /** 上述尺寸对应的参考屏幕高度（CS 的 cl_crosshair_screen_height）；<=0 表示按 GUI 像素处理（旧行为） */
    public int refHeight = 1080;

    // ---- 颜色 ----
    public int color = 0xFFFFFFFF;       // ARGB
    public int outlineColor = 0xFF000000;
    public boolean outline = true;
    public int outlineWidth = 1;

    // ---- 动态扩散 ----
    public boolean dynamicSpread = false;
    public float spreadScale = 1.0f;

    // ---- 瞄准计时 ----
    public boolean aimTimerEnabled = false;
    public boolean aimTimerSound = true;
    /** 计时面板相对屏幕中心的偏移（像素） */
    public int aimTimerHudX = 0;
    public int aimTimerHudY = 0;
    // ---- 瞄准大师（azusa AIM_OPTIONS 对应）----
    public boolean aimMode = false;              // AIM_MODE
    public float aimMouseSensitivity = 1.0f;     // AIM_MOUSE_SENSITIVITY 0.1-5.0
    // sensGroup / sensValue 已存在，对应 AIM_SENS_GAME / AIM_SENS_VALUE

    // ---- CS 移动系统 ----
    // 默认值取自 Valve 官方 CS2 cvar 默认（developer.valvesoftware.com 的 CS2 cvar 列表）：
    //   sv_friction 5.2 / sv_accelerate 5.5 / sv_stopspeed 80 / sv_airaccelerate 12
    //   sv_maxspeed 320（全局上限；武器实际最高速 250 hu/s = 4.76 m/s，对应 MC 的 walk 速度）
    //   sv_air_max_wishspeed 30（空中 wishdir 投影上限，即 air-strafe 加速的天花板）
    public boolean csMovement = false;
    public float svFriction = 5.2f;
    public float svAccelerate = 5.5f;
    public float svAirAccelerate = 12.0f;
    public float svMaxAirSpeed = 30.0f;
    public float svJumpImpulse = 290.0f;
    public float speedMul = 3.25f;
    public float svGravity = 800.0f;
    public float svStopSpeed = 80.0f;
    public float speedCoefficient = 0.9f;
    public float speedCap = 0.0f;
    /** 连跳：落地瞬间自动起跳（按住移动即可持续跳），对应 CS 的 bunny hop */
    public boolean autoBhop = true;
    /** 空中转向强度 0..1（已停用，保留字段以兼容旧配置） */
    public float csAirSteer = 0.35f;
    /** 实验：用 Source 模型替换 travel 的加速/摩擦曲线（水平速度仍夹在原版上限内） */
    public boolean csSourceModel = false;
    public boolean autoStepUp = false;
    public boolean cssCrouchJump = true;
    public boolean disableSprint = false;
    /** 开发者选项：开启后在 CS 移动页显示 sv_* 参数滑条（默认隐藏） */
    public boolean devOptions = false;

    public java.util.List<String> aimTimerEntities = new java.util.ArrayList<>(java.util.List.of(
            "minecraft:zombie", "minecraft:skeleton", "minecraft:creeper", "minecraft:spider",
            "minecraft:enderman", "minecraft:witch", "minecraft:blaze", "minecraft:slime",
            "minecraft:phantom", "minecraft:drowned", "minecraft:pillager", "minecraft:vindicator",
            "minecraft:ravager", "minecraft:wither_skeleton", "minecraft:piglin_brute",
            "minecraft:guardian", "minecraft:shulker", "minecraft:magma_cube", "minecraft:ghast"));

    // ---- 透明度 ----
    public int alpha = 255;

    // ---- 运行期插值量（不存盘） ----
    private transient float currentSpread = 0f;

    public static CrosshairConfig get() {
        if (INSTANCE == null) INSTANCE = load();
        return INSTANCE;
    }

    public static CrosshairConfig load() {
        if (Files.exists(FILE)) {
            try {
                String json = Files.readString(FILE, StandardCharsets.UTF_8);
                CrosshairConfig c = GSON.fromJson(json, CrosshairConfig.class);
                if (c != null) {
                    c.clamp();
                    return c;
                }
            } catch (Exception e) {
                System.err.println(String.format("[aimcore] 准星配置读取失败，使用默认值: %s", e.getMessage()));
            }
        }
        CrosshairConfig c = new CrosshairConfig();
        c.save();
        return c;
    }

    public void save() {
        clamp();
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (Throwable e) {
            System.err.println(String.format("[aimcore] 准星配置保存失败: %s", String.valueOf(e)));
        }
    }

    public void clamp() {
        length = clampF(length, 0f, 64f);
        thickness = clampF(thickness, 0.1f, 16f);
        gap = clampF(gap, 0f, 64f);
        dotSize = clampF(dotSize, 0.5f, 16f);
        refHeight = clampInt(refHeight, 0, 4320);
        outlineWidth = clampInt(outlineWidth, 0, 4);
        alpha = clampInt(alpha, 0, 255);
        style = clampInt(style, 0, 4);   // 样式共 5 种（0=静态十字 … 4=空心方块）
        outlineMode = clampInt(outlineMode, 0, 2);
        sensGroup = clampInt(sensGroup, 0, 5);
        if (sensValue < 0.01f) sensValue = 0.01f;
        if (sensValue > 200f) sensValue = 200f;
        sensDpi = clampInt(sensDpi, 100, 3200);
        if (aimTimerEntities == null) aimTimerEntities = new java.util.ArrayList<>();
        aimMouseSensitivity = clampF(aimMouseSensitivity, 0.1f, 5.0f);
        aimTimerHudX = clampInt(aimTimerHudX, -400, 400);
        aimTimerHudY = clampInt(aimTimerHudY, -400, 400);
        csAirSteer = clampF(csAirSteer, 0f, 1f);
        svFriction = clampF(svFriction, 0f, 20f);
        svAccelerate = clampF(svAccelerate, 0f, 50f);
        svAirAccelerate = clampF(svAirAccelerate, 0f, 5000f);
        svMaxAirSpeed = clampF(svMaxAirSpeed, 0f, 200f);
        svJumpImpulse = clampF(svJumpImpulse, 0f, 1000f);
        speedMul = clampF(speedMul, 0.1f, 20f);
        svGravity = clampF(svGravity, 0f, 3000f);
        svStopSpeed = clampF(svStopSpeed, 0f, 500f);
        speedCoefficient = clampF(speedCoefficient, 0f, 2f);
        speedCap = clampF(speedCap, 0f, 500f);
        if (spreadScale < 0.1f) spreadScale = 0.1f;
        if (spreadScale > 6.0f) spreadScale = 6.0f;
    }

    private static int clampInt(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static float clampF(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /** 应用透明度到颜色 */
    public int effectiveColor() {
        int a = (color >>> 24) & 0xFF;
        a = a * alpha / 255;
        return (a << 24) | (color & 0x00FFFFFF);
    }

    public int effectiveOutlineColor() {
        int a = (outlineColor >>> 24) & 0xFF;
        a = a * alpha / 255;
        return (a << 24) | (outlineColor & 0x00FFFFFF);
    }

    public float getCurrentSpread() { return currentSpread; }
    public void setCurrentSpread(float v) { currentSpread = v; }
}
