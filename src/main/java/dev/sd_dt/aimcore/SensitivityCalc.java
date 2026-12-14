package dev.sd_dt.aimcore;

/**
 * 灵敏度换算。
 *
 * <p>统一口径：所有游戏都换算成「每鼠标计数转过的角度」(deg/count)，这是唯一与 DPI、
 * 分辨率、Windows 指针加速无关的量，也是各家换算站/工具用的口径。
 *
 * <p>各游戏 deg/count = 灵敏度 × yaw 系数（sens=1 时的 deg/count）。三个引擎家族覆盖了绝大多数 FPS：
 * <ul>
 *   <li>Source / Quake 血统 yaw = <b>0.022</b>：CS2、CS:GO、CS1.6、Apex、TF2、Titanfall 2、Deadlock、
 *       Quake Champions、HL2、L4D2（Valve 自家 m_yaw 默认值，二十多年没变）</li>
 *   <li>Valorant yaw = <b>0.070</b>（所以 CS ≈ Valorant × 3.1818）</li>
 *   <li>Overwatch 血统 yaw = <b>0.0066</b>：OW2、现代 CoD / Warzone、Marvel Rivals、The Finals</li>
 *   <li>R6 = 0.00573、Fortnite = 0.00556（填百分数）、PUBG = 0.00222 —— 这三个是社区标定，
 *       受 FOV / 倍镜系数影响，标了 ≈</li>
 * </ul>
 *
 * <p>**Minecraft 不是线性的**：`MinecraftClient` 里
 * <pre>
 *   double f = options.getMouseSensitivity().getValue() * 0.6 + 0.2;  // 0.2 .. 0.8
 *   double g = f * f * f;                                            // 立方
 *   double h = g * 8.0;
 *   player.changeLookDirection(dx * h, dy * h);                      // × getYawSpeed() = 0.15
 * </pre>
 * 即 {@code degPerCount = 0.15 × 8 × (0.6·sens + 0.2)³ = 1.2 × (0.6·sens + 0.2)³}。
 * 默认 0.5 时正好是 0.15 —— 但这是三次曲线，**不能按比例反解**：
 * 以前按 0.15 线性换算，CS2 灵敏度 2 会算出 MC 0.293，正确值是 0.221（差 33%）。
 *
 * <p>顺带一个硬限制：MC 滑杆 0..1 对应 deg/count 0.0096 .. 0.6144，
 * 也就是 CS 灵敏度低于 ≈0.44 或高于 ≈27.9 时在 MC 里没有对应值（会夹到边界）。
 */
public final class SensitivityCalc {

    private SensitivityCalc() {}

    /** 分组名（deg/count 系数相同的游戏合并在一个按钮下） */
    public static final String[] GROUPS = {
        "Source 系 0.022",
        "Valorant 0.070",
        "OW2/CoD/Rivals 0.0066",
        "彩虹六号 ≈0.00573",
        "堡垒之夜 ≈0.00556",
        "PUBG ≈0.00222"
    };

    /**
     * 每组的 yaw 系数：sens=1 时每计数转过的角度（deg/count）。
     *
     * <p>来源（2026-12 核实）：geargeeksgaming.com/data/game-sensitivity-constants（实测法复核过 Source 0.022：
     * CS2 sens 1.0 / 800 DPI 实测 51.9 cm = 0.02202）、frameratetest.com/sensitivity-converter、
     * mouse-sensitivity.com。Valve 自家 m_yaw 默认 0.022 已写在 CS2 cvar 文档里。
     */
    public static final double[] FACTORS = {
        0.022,     // CS2 / CS:GO / CS1.6 / Apex / TF2 / Titanfall 2 / Deadlock / Quake / HL2 / L4D2
        0.070,     // Valorant（CS ≈ Valorant × 3.1818）
        0.0066,    // Overwatch 2 / 现代 CoD(Warzone) / Marvel Rivals / The Finals
        0.00573,   // Rainbow Six Siege（随 FOV 变化，取社区标定值）
        0.00556,   // Fortnite（**输入百分比**：游戏里显示 7.0% 就填 7）
        0.00222    // PUBG（腰射；各倍镜另有独立系数）
    };

    /** 每组的输入提示（渲染在按钮下面，避免填错量纲） */
    public static final String[] HINTS = {
        "填游戏内 Mouse Sensitivity（常见 1.0~3.0）",
        "填 Settings→General 的 Sensitivity（常见 0.2~0.6）",
        "填 Options→Controls 的 Sensitivity（常见 3~10）",
        "填 Options 里的 Hipfire Sensitivity（常见 8~15）",
        "填 X-Axis Sensitivity 的**百分比数字**（如 7.0%）",
        "填腰射 Sensitivity（常见 25~45）"
    };

    /** MC 的 yaw speed 常量（Entity.getYawSpeed()） */
    private static final double MC_YAW_SPEED = 0.15;
    /** MC 滑杆映射：f = sens × 0.6 + 0.2 */
    private static final double MC_SLOPE = 0.6;
    private static final double MC_BASE = 0.2;
    /** MC 立方 + 缩放：h = f³ × 8，最终 deg/count = 0.15 × 8 × f³ = 1.2 × f³ */
    private static final double MC_CUBE_SCALE = 8.0;

    public static int groupCount() { return GROUPS.length; }

    public static String groupName(int g) {
        if (g >= 0 && g < GROUPS.length) return GROUPS[g];
        return GROUPS[0];
    }

    /** 输入量纲提示（Fortnite 要填百分数，别填 0.07） */
    public static String hint(int g) {
        if (g >= 0 && g < HINTS.length) return HINTS[g];
        return HINTS[0];
    }

    /** 该游戏灵敏度对应的 deg/count */
    public static double degPerCount(int group, double sens) {
        if (sens <= 0) return 0.0;
        return sens * factor(group);
    }

    private static double factor(int g) {
        if (g >= 0 && g < FACTORS.length) return FACTORS[g];
        return FACTORS[0];
    }

    /** 给定 MC 灵敏度，返回每计数转过的角度（deg/count） */
    public static double mcDegPerCount(double mcSens) {
        double f = mcSens * MC_SLOPE + MC_BASE;
        return MC_YAW_SPEED * MC_CUBE_SCALE * f * f * f;
    }

    /** 给定目标 deg/count，反解 MC 灵敏度（立方根，结果夹到 0..1） */
    public static double mcSensFromDegPerCount(double degPerCount) {
        if (degPerCount <= 0) return 0.5;
        double f = Math.cbrt(degPerCount / (MC_YAW_SPEED * MC_CUBE_SCALE));
        double v = (f - MC_BASE) / MC_SLOPE;
        if (v < 0.0) v = 0.0;
        if (v > 1.0) v = 1.0;
        return v;
    }

    /** 换算成 Minecraft 灵敏度（0.0 ~ 1.0） */
    public static double toMinecraft(int group, double sens) {
        double deg = degPerCount(group, sens);
        if (deg <= 0) return 0.5;
        return mcSensFromDegPerCount(deg);
    }

    /** 该灵敏度是否超出 MC 滑杆能表达的范围（会被夹到 0 或 1） */
    public static boolean outOfRange(int group, double sens) {
        double deg = degPerCount(group, sens);
        if (deg <= 0) return false;
        return deg < MC_YAW_SPEED * MC_CUBE_SCALE * 0.008   // sens=0 端 0.0096
                || deg > MC_YAW_SPEED * MC_CUBE_SCALE;      // sens=1 端 0.6144
    }

    /** cm/360（基于 DPI）：360° 需要多少个计数 → 多少英寸 → 多少厘米 */
    public static double cm360(int group, double sens, double dpi) {
        if (dpi <= 0) return 0.0;
        double degPerCount = degPerCount(group, sens);
        if (degPerCount <= 0) return 0.0;
        return (360.0 / degPerCount) / dpi * 2.54;
    }

    /** MC 自己的 cm/360，用来核对换算后手感是否一致 */
    public static double cm360Mc(double mcSens, double dpi) {
        if (dpi <= 0) return 0.0;
        double degPerCount = mcDegPerCount(mcSens);
        if (degPerCount <= 0) return 0.0;
        return (360.0 / degPerCount) / dpi * 2.54;
    }

    /** 从 Minecraft 灵敏度反推该组的游戏灵敏度 */
    public static double fromMinecraft(int group, double mcSens) {
        double f = factor(group);
        if (f <= 0) return 0;
        return mcDegPerCount(mcSens) / f;
    }
}
