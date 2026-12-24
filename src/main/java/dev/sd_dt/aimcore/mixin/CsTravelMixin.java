package dev.sd_dt.aimcore.mixin;

import dev.sd_dt.aimcore.CrosshairConfig;
import dev.sd_dt.aimcore.OlelandCompat;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 起源引擎（Source / CS:GO）移动模型，与 MC 原版逻辑共存。
 *
 * 注入点：LivingEntity.travel(Vec3d) = method_6091 的 HEAD，cancellable。
 *
 * ============================ CS 侧：CGameMovement ============================
 * <pre>
 * void Friction() {                                   // 仅在地面调用
 *   speed = |v|; if (speed < 0.1) return;
 *   control = (speed < sv_stopspeed) ? sv_stopspeed : speed;
 *   drop = control * sv_friction * frametime * surfaceFriction;
 *   v *= max(speed - drop, 0) / speed;
 * }
 * void Accelerate(wishdir, wishspeed, accel) {
 *   addspeed = wishspeed - DotProduct(v, wishdir);
 *   if (addspeed <= 0) return;                        // 逆着按不加速，只吃摩擦 => 急停
 *   accelspeed = min(accel * frametime * wishspeed, addspeed);
 *   v += accelspeed * wishdir;
 * }
 * void AirAccelerate(wishdir, wishspeed, accel) {
 *   wishspd = min(wishspeed, GetAirSpeedCap());       // 30 hu/s
 *   addspeed = wishspd - DotProduct(v, wishdir);      // 上限作用在「投影」上
 *   if (addspeed <= 0) return;
 *   accelspeed = min(accel * frametime * wishspeed, addspeed);  // 用未截断的 wishspeed
 *   v += accelspeed * wishdir;
 * }                                                    // 空中没有 Friction
 * </pre>
 * 三条关键事实：
 *  1) 空中零水平摩擦 —— 松开所有键速度与方向都不变（动量自己就保住了，不需要任何保持代码）；
 *     也正因为没有牵引，转视角不会把动量掰向准星。
 *  2) 空中加速只补「wishdir 投影」，投影上限 30 hu/s —— A/D 侧向加速能变快靠的就是它。
 *  3) 地面先摩擦后加速，addspeed ≤ 0 就不加速 —— 按反方向自然秒停，不需要特判。
 *
 * ============================ MC 侧：必须保住的原版行为 ============================
 *  1) 重力在 move() **之后**结算（与原版 travelMidAir 一致）。提前扣会吃掉起跳当 tick 的 0.42
 *     位移，表现就是「跳不上一格」。
 *  2) 输入向量直接用注入进来的 `movementInput`（= 新版 MC 的 (sidewaysSpeed, upwardSpeed,
 *     forwardSpeed)），它**已经**经过 ClientPlayerEntity.applyMovementSpeedFactors 处理：
 *     打平 0.98 / 潜行 SNEAKING_SPEED(0.3) / 使用物品减速 / 方向性系数。归一化前先取模长，
 *     所以潜行、吃东西、侧后走的减速全部原样继承，不会像自读 playerInput 那样丢光。
 *  3) 起跳当 tick 原版 isOnGround() 仍是 true（jump() 只改 y 速度，不翻 onGround）。
 *     用 `vy > 0.02` 识别这一 tick，按「已离地」走 AirMove —— 这才是 Source 的顺序
 *     （CheckJumpButton 之后立刻 AirMove，不再吃 Friction）。
 *  4) 方块滑度（冰 / 黏液）：原版靠 slipperiness 调摩擦，这里把它换算成摩擦系数缩放，
 *     否则冰面会变成普通地面。用整块冰 0.98 → 系数 ≈ 0.05，与「几乎无摩擦」一致。
 *  5) 位移用 MovementType.SELF + Entity.move()，台阶、碰撞、落地伤害、撞墙清零速度
 *     （Entity.move 里 horizontalCollision 会把对应轴速度置 0）全部交给原版。
 *  6) 出生点保护、-/spectator、载具、激流、鞘翅、游泳、水中、岩浆、攀爬、缓降、漂浮
 *     一律直接 return 交还原版。
 *
 * 单位换算：1 hu = 1.905 cm，MC tick = 0.05 s（Source 0.015 s）
 *   30 hu/s → 0.0286 格/tick（GetAirSpeedCap）
 *   75 hu/s → 0.0714 格/tick（stopspeed）
 *   wishspeed = movement_speed × 2.383（0.1 → 0.238 格/tick ≈ 250 hu/s，对齐 CS 走速；
 *   疾跑属性 0.13 → 0.310，速度药水按等级继续叠乘，不再有写死的上限）
 */
@Mixin(LivingEntity.class)
public abstract class CsTravelMixin {

    private static boolean LOGGED = false;
    private static int DIAG_HITS = 0;
    private static int DIAG_AIR = 0;
    private static boolean SANDBOX_LOGGED = false;

    /** 原版重力（EntityAttributes.GRAVITY 默认值）与垂直阻尼 */
    private static final double GRAVITY = 0.08;
    private static final double VERTICAL_DRAG = 0.98;

    /** MC 一 tick 的秒数 */
    private static final double TICK = 0.05;
    /** 1 Source unit = 1.905 cm */
    private static final double HU = 0.01905;
    /** movement_speed 属性 -> wishspeed（0.1 -> 250 hu/s = 0.238125 格/tick） */
    private static final double MS_TO_WISH = 2.38125;
    /** sv_maxspeed 320 hu/s：CS 的 wishspeed 硬顶（= 0.3048 格/tick） */
    private static final double SV_MAXSPEED = 320.0 * HU * TICK;
    /** 兜底硬顶（格/tick）：1.0 ≈ 20 m/s，避免参数写飞被服务端踢 */
    private static final double HARD_AIR_CAP = 1.0;
    /**
     * 默认水平速度上限（格/tick）= sv_maxspeed 320 hu/s × 1.10 ≈ 0.335（≈ 6.7 格/秒）。
     *
     * <p>为什么必须有这一条：Source 空中没有摩擦，而 air-strafe 每 tick 都能把速度往
     * wishdir 的投影补最多 30 hu/s —— 交替 A/D + 转视角时这是**指数增长**，
     * 原版 CS 靠「落地那一 tick 吃地面摩擦」把它压住；本实现为了不打断连跳链条，
     * 起跳 tick 不吃摩擦，于是速度会一路涨（实测被跑到 16 格/秒）。
     * 因此这里给一个 CS 量级的硬上限：允许 strafe 收益（比走路快 10%），但不允许飞。
     */
    private static final double DEFAULT_SPEED_CAP = 320.0 * HU * TICK * 1.10;

    /**
     * 急停（counter-strafe）补偿系数。
     * CS 里急停没有特判：反按方向键让 addspeed 变正、Accelerate 反向加速，同时 Friction 照常
     * 扣速。但 CS 的 tick 是 15 ms，从满速降到「精确区」（34% 最高速）要 ~5 tick = 80 ms，
     * 完全停住 7~8 tick = 110~125 ms；MC 一 tick 就是 50 ms，且键盘输入按 tick 采样，
     * 人类点一下 60~100 ms 常常只落到 1 tick —— 照搬数值的话「点一下反方向」只掉 0.1，
     * 手感上就等于原来那个急停没了。
     * 所以按「同一现实时间」补偿：反向输入时摩擦 ×1.6、反向加速 ×3，
     * 满速反按 1 tick（50 ms）即归零，与 CS 的 80 ms 进入精确区同一量级。
     */
    private static final double COUNTER_FRICTION = 1.4;
    private static final double COUNTER_ACCEL = 2.0;
    /** 低于这个水平速度直接吸附到 0，避免「按了反方向还在漂」 */
    private static final double STOP_EPS = 0.03;
    /** 普通方块的滑度，用来把 slipperiness 归一化成摩擦系数 */
    private static final float BASE_SLIP = 0.6f;

    /** 上一 tick（非起跳 tick）的水平速度，用来剥掉原版疾跑跳的 +0.2 水平冲量 */
    private static double LAST_H = 0.0;

    static {
        System.out.println("[aimcore] CsTravelMixin applied");
    }

    @Inject(method = "method_6091", at = @At("HEAD"), cancellable = true, require = 0)
    private void aimcore$travel(Vec3d movementInput, CallbackInfo ci) {
        Object self = this;
        if (!(self instanceof ClientPlayerEntity)) return;
        ClientPlayerEntity pl = (ClientPlayerEntity) self;

        CrosshairConfig cfg;
        try { cfg = CrosshairConfig.get(); } catch (Throwable t) { return; }

        if (DIAG_HITS < 5) {
            DIAG_HITS++;
            Vec3d dv = pl.getVelocity();
            System.out.println(String.format(
                    "[aimcore] travel 命中 #%d csMovement=%s source=%s creative=%s spectator=%s ground=%s v=(%.3f,%.3f)",
                    DIAG_HITS, cfg.csMovement, cfg.csSourceModel, pl.isCreative(), pl.isSpectator(),
                    pl.isOnGround(), dv.x, dv.z));
        }

        if (!cfg.csMovement) return;

        // ---- Oleland 本地沙盒兼容：沙盒世界里自动停用 CS 移动（交回原版物理）----
        // 沙盒期间 Oleland 把客户端接到它自己的内置服务器（SandboxServer）。此时若仍走
        // Source 模型，离开沙盒回到真实服务器（TSL/SURV）会被踢：「收到了包含非法玩家移动
        // 的数据包」（multiplayer.disconnect.invalid_player_movement，见 latest.log
        // 23:23:42 / 23:38:03 两次都发生在 Sandbox left 后 2 秒内）。退出沙盒后自动恢复。
        if (OlelandCompat.inSandbox()) {
            if (!SANDBOX_LOGGED) {
                SANDBOX_LOGGED = true;
                System.out.println("[aimcore] Oleland 沙盒世界：已自动停用 CS 移动（交回原版物理）");
            }
            return;
        }
        if (SANDBOX_LOGGED) {
            SANDBOX_LOGGED = false;
            System.out.println("[aimcore] 已离开 Oleland 沙盒世界：CS 移动自动恢复");
        }

        // ---- 外部自动寻路（Oleda / Baritone）接管输入时，整段交回原版 ----
        // 这类模组把 ClientPlayerEntity.input（field_3913）换成自己的 Input 子类
        // （cn.oleda.find.libs.baritone.utils.PlayerMovementInput），由寻路器驱动按键。
        // 它的寻路代价 / 跳跃轨迹都是按**原版物理**预演的（地面 0.216 巡航、空中 0.91 阻尼），
        // 被 Source 模型接管后实际轨迹和预演对不上 -> 卡墙、跳过头、绕不出路。
        // 检测到外部输入控制就整段 return（连 speedCap 硬夹也不做），与原模组行为一致。
        if (aimcore$externalInputControl(pl)) return;

        // 不能用 isCreative() 一刀切：创造模式里跑跳也要生效，真正该交回原版的是「创造飞行」
        boolean flying = false;
        try { flying = pl.getAbilities().flying; } catch (Throwable ignored) {}
        boolean exotic = pl.isSpectator() || flying || pl.hasVehicle() || pl.isUsingRiptide()
                || pl.isGliding() || pl.isSwimming() || pl.isTouchingWater() || pl.isInLava();

        // ---- 外部速度注入的硬夹紧（必须放在所有闸之前）----
        // 矛的「突进」附魔、钩爪、其他模组的 dash 都是**在 travel 之前直接 setVelocity**，
        // 等于绕过了下面的整个模型（也因此绕过了速度上限）。这里每次 travel 开头先把
        // 超限的水平速度等比夹回上限，无论后面走原版还是走 Source 模型都成立。
        // 不算「注入」的两类保持原样：受伤击退（原版手感）与 riptide/鞘翅/载具/飞行（原版特性）。
        if (!exotic && pl.hurtTime == 0) aimcore$hardClamp(pl, cfg);

        // 起跳当 tick 的判定要在任何闸之前做：原版 jump() 在 travel 之前就把
        // 「疾跑跳 +0.2 水平冲量」塞进速度里了，基准值必须取上一 tick 的。
        Vec3d vel0 = pl.getVelocity();
        boolean takeoff0 = pl.isOnGround() && vel0.y > 0.02;
        if (!takeoff0) {
            LAST_H = Math.sqrt(vel0.x * vel0.x + vel0.z * vel0.z);
        }

        if (exotic) return;
        // 受伤（击退）期间交回原版：原版空中 0.91 阻尼是击退手感的一部分，
        // 我们的空中零阻尼会让击退飞得离谱。
        if (pl.hurtTime > 0) return;
        if (aimcore$exoticState(pl)) return;

        if (!LOGGED) {
            LOGGED = true;
            System.out.println("[aimcore] CsTravelMixin 正在接管移动（Source 模型已生效）");
        }

        try {
            if (aimcore$run(pl, cfg, movementInput, takeoff0)) ci.cancel();
        } catch (Throwable ignored) {
            // 出任何异常都放弃 cancel，退回原版 travel
        }
    }

    /**
     * 外部模组（自动寻路 / Baritone / Oleda 内置 Baritone）是否正在接管玩家输入。
     *
     * <p>Baritone 的 InputOverrideHandler.onTick 在「有强制输入或正在寻路」时把
     * player.input 换成 PlayerMovementInput（Input 的子类），空闲时换回原版 KeyboardInput。
     * 只认这两种外部输入类名；原版 KeyboardInput 或其它非寻路输入一律返回 false。
     */
    private static boolean aimcore$externalInputControl(ClientPlayerEntity pl) {
        try {
            Object in = pl.input;
            if (in == null) return false;
            String n = in.getClass().getName();
            if (n.endsWith("KeyboardInput")) return false;
            return n.contains("baritone") || n.contains("PlayerMovementInput")
                    || n.contains("InputOverride");
        } catch (Throwable t) {
            return false;
        }
    }

    /** 攀爬 / 缓降 / 漂浮：这些状态的垂直逻辑归原版 */
    private static boolean aimcore$exoticState(ClientPlayerEntity pl) {
        try {
            if (pl.isClimbing()) return true;
            if (pl.hasStatusEffect(StatusEffects.SLOW_FALLING)) return true;
            if (pl.hasStatusEffect(StatusEffects.LEVITATION)) return true;
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** @return true = 本 tick 已被接管（调用方要 cancel 原版 travel） */
    private static boolean aimcore$run(ClientPlayerEntity pl, CrosshairConfig cfg, Vec3d mi,
                                       boolean takeoff) {
        boolean onGround = pl.isOnGround();
        Vec3d v = pl.getVelocity();
        double vx = v.x, vy = v.y, vz = v.z;

        if (onGround && !takeoff) {
            if (!cfg.csSourceModel) {
                return false;   // 地面交回原版
            }
            aimcore$ground(pl, cfg, mi, vx, vy, vz);
            return true;
        }

        aimcore$air(pl, cfg, mi, vx, vy, vz, takeoff);
        return true;
    }

    // ================================ 地面 ================================
    private static void aimcore$ground(ClientPlayerEntity pl, CrosshairConfig cfg, Vec3d mi,
                                       double vx, double vy, double vz) {
        double ms = aimcore$movementSpeed(pl);
        double[] wish = aimcore$wish(pl, mi);
        // wish[0], wish[1] = 单位方向; wish[2] = 输入模长（含潜行/用物/方向系数）
        double wishspeed = aimcore$wishSpeed(ms, wish);

        double speed = Math.sqrt(vx * vx + vz * vz);

        // 0) 反按判定（急停）：wish 方向与当前速度夹角 > 90°（投影为负）
        boolean counter = wish != null && (vx * wish[0] + vz * wish[1]) < -0.005;

        // 1) Friction：drop = max(speed, stopspeed) * sv_friction * frametime * 摩擦系数
        if (speed > 1.0E-4) {
            double stop = Math.max(0.0, cfg.svStopSpeed) * HU * TICK;
            double control = Math.max(speed, stop);
            double surface = aimcore$surfaceFriction(pl);
            double drop = control * Math.max(0.0, cfg.svFriction) * TICK * surface;
            if (counter) drop *= COUNTER_FRICTION;      // 急停：摩擦加强
            double ns = Math.max(0.0, speed - drop);
            double s = ns / speed;
            vx *= s;
            vz *= s;
        }

        // 2) Accelerate：只补 wishdir 投影不足的部分；顺着按（addspeed<=0）完全不加速
        if (wish != null) {
            double cur = vx * wish[0] + vz * wish[1];
            double add = wishspeed - cur;
            if (add > 0.0) {
                double accelspeed = Math.max(0.0, cfg.svAccelerate) * TICK * wishspeed;
                if (counter) accelspeed *= COUNTER_ACCEL;  // 急停：反向加速加强
                double a = Math.min(add, accelspeed);
                if (a > 0.0) {
                    vx += wish[0] * a;
                    vz += wish[1] * a;
                }
            }
        }

        // 3) 速度上限：地面同样夹（连跳落地那一 tick 不减速，靠这里兜住）
        double limG = aimcore$speedLimit(cfg);
        double gspd = Math.sqrt(vx * vx + vz * vz);
        if (gspd > limG && gspd > 1.0E-6) {
            double s = limG / gspd;
            vx *= s;
            vz *= s;
        }

        // 4) 急停收尾：反向输入且残余速度已很低 → 直接吸附 0
        if (counter && Math.sqrt(vx * vx + vz * vz) < STOP_EPS) {
            vx = 0.0;
            vz = 0.0;
        }

        aimcore$moveAndFinish(pl, vx, vy, vz);
    }

    // ================================ 空中 ================================
    private static void aimcore$air(ClientPlayerEntity pl, CrosshairConfig cfg, Vec3d mi,
                                    double vx, double vy, double vz, boolean takeoff) {
        // 剥掉原版「疾跑跳 +0.2 水平冲量」——CS 的起跳不额外给水平速度。
        // 不剥掉的话每跳白送 0.2 格/tick，连跳两下就顶到硬顶。
        if (takeoff) {
            double vh = Math.sqrt(vx * vx + vz * vz);
            double base = Math.max(0.0, LAST_H);
            if (vh > base + 0.03 && vh > 1.0E-6) {
                double s = base / vh;
                vx *= s;
                vz *= s;
            }
        }

        double ms = aimcore$movementSpeed(pl);
        double[] wish = aimcore$wish(pl, mi);
        double wishspeed = aimcore$wishSpeed(ms, wish);

        // GetAirSpeedCap()：投影上限 30 hu/s（可配置），这是 CS 空中加速的全部秘密
        double capProj = Math.max(0.0, cfg.svMaxAirSpeed) * HU * TICK;
        if (capProj > wishspeed) capProj = wishspeed;

        if (wish != null) {
            double cur = vx * wish[0] + vz * wish[1];
            double add = capProj - cur;
            if (add > 0.0) {
                // accelspeed 用的是**未截断**的 wishspeed。
                // svAirAccelerate 必须夹到 15 以内：它是「每 tick 最多补多少」，
                // 写飞了就会让「空中按反方向」变成一 tick 反向（addspeed 从 0.31 起跳）。
                // CS:GO 默认 12 → 每 tick 补 12*0.05*0.233 = 0.14 格/tick，
                // 与 CS 每秒 45 hu 的空中制动是同一量级。
                double accelAir = Math.min(Math.max(0.0, cfg.svAirAccelerate), 15.0);
                double accelspeed = accelAir * TICK * wishspeed;
                double a = Math.min(add, accelspeed);
                if (a > 0.0) {
                    vx += wish[0] * a;
                    vz += wish[1] * a;
                }
            }
        }

        // 空中没有任何水平阻尼（Source 的 AirMove 不调 Friction），
        // 但必须有硬上限，否则 air-strafe 会指数加速（见 DEFAULT_SPEED_CAP 注释）
        double lim = aimcore$speedLimit(cfg);
        double h = Math.sqrt(vx * vx + vz * vz);
        if (h > lim && h > 1.0E-6) {
            double s = lim / h;
            vx *= s;
            vz *= s;
        }

        if (DIAG_AIR < 40) {
            DIAG_AIR++;
            System.out.println(String.format(
                    "[aimcore] air v=(%.3f,%.3f) |v|=%.3f wish=%.3f capProj=%.3f input=%s",
                    vx, vz, Math.sqrt(vx * vx + vz * vz), wishspeed, capProj, wish != null));
        }

        aimcore$moveAndFinish(pl, vx, vy, vz);
    }

    /**
     * 位移 + 结算。重力必须在 move 之后才扣（原版顺序），否则起跳当 tick 少位移 0.087 格。
     */
    private static void aimcore$moveAndFinish(ClientPlayerEntity pl, double vx, double vy, double vz) {
        pl.setVelocity(vx, vy, vz);
        pl.move(MovementType.SELF, pl.getVelocity());
        Vec3d after = pl.getVelocity();
        pl.setVelocity(after.x, (after.y - GRAVITY) * VERTICAL_DRAG, after.z);
    }

    /**
     * wishdir（世界坐标单位向量）与输入模长。
     *
     * 直接用注入进来的 movementInput：它已经过 applyMovementSpeedFactors
     * （0.98 / 潜行 / 用物 / 方向性系数），归一化前先存模长，减速才不会丢。
     * 转换公式与原版 Entity.movementInputToVelocity 完全一致：
     *   v.x = in.x * cos - in.z * sin
     *   v.z = in.z * cos + in.x * sin
     * （yaw = 0 面向 +Z）
     *
     * @return {dirX, dirZ, mag}；无输入返回 null
     */
    private static double[] aimcore$wish(ClientPlayerEntity pl, Vec3d mi) {
        if (mi == null) return null;
        double ix = mi.x, iz = mi.z;
        double len = Math.sqrt(ix * ix + iz * iz);
        if (len < 1.0E-4) return null;
        double yaw = Math.toRadians(pl.getYaw());
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        double dx = (ix * cos - iz * sin) / len;
        double dz = (iz * cos + ix * sin) / len;
        double mag = Math.min(len, 1.0);
        double dl = Math.sqrt(dx * dx + dz * dz);
        if (dl < 1.0E-6) return null;
        return new double[]{dx / dl, dz / dl, mag};
    }

    /** 水平速度上限：speedCap>0 用玩家设定，否则用 DEFAULT_SPEED_CAP；绝对不超过 HARD_AIR_CAP */
    private static double aimcore$speedLimit(CrosshairConfig cfg) {
        double lim = DEFAULT_SPEED_CAP;
        if (cfg.speedCap > 0.01) lim = cfg.speedCap;
        return Math.min(Math.max(0.05, lim), HARD_AIR_CAP);
    }

    /**
     * 把已经超限的水平速度等比夹回上限（竖直分量不动）。
     * 专门对付「在 travel 之前 setVelocity」的外部来源：突进附魔 / 钩爪 / 其它模组的 dash。
     */
    private static void aimcore$hardClamp(ClientPlayerEntity pl, CrosshairConfig cfg) {
        Vec3d v = pl.getVelocity();
        double h = Math.sqrt(v.x * v.x + v.z * v.z);
        double lim = aimcore$speedLimit(cfg);
        if (h > lim && h > 1.0E-6) {
            double s = lim / h;
            pl.setVelocity(v.x * s, v.y, v.z * s);
        }
    }

    /** 目标速度：movement_speed × 2.38125 × 输入模长（潜行 0.3、吃东西 0.35 等已含在模长里），
     *  再按 CS 的 sv_maxspeed（320 hu/s）夹顶 —— 正是这一步让「速度药水连喝三级」也不会飞出关键帧。 */
    private static double aimcore$wishSpeed(double ms, double[] wish) {
        double base = Math.max(0.02, Math.min(ms * MS_TO_WISH, SV_MAXSPEED));
        if (wish == null) return base;
        return Math.max(0.01, base * wish[2]);
    }

    /**
     * 方块滑度 -> 摩擦系数缩放。
     *
     * 原版 travelMidAir 用 `f = slipperiness; g = f * 0.91`、`getMovementSpeed(f)` 体现冰面，
     * 这里不做原版的阻尼，改成缩 friction，否则冰会变成普通地面。
     *   普通方块 0.6 -> 1.0；冰 0.98 -> 0.05；黏液 0.8 -> 0.5
     */
    private static double aimcore$surfaceFriction(ClientPlayerEntity pl) {
        try {
            float slip = pl.getEntityWorld()
                    .getBlockState(pl.getVelocityAffectingPos())
                    .getBlock().getSlipperiness();
            if (slip <= BASE_SLIP) return 1.0;
            double f = (1.0 - slip) / (1.0 - BASE_SLIP);
            return Math.max(0.05, Math.min(1.0, f));
        } catch (Throwable t) {
            return 1.0;
        }
    }

    /** movement_speed 属性：0.1 基础，疾跑 +30%，速度药水按等级叠乘 */
    private static double aimcore$movementSpeed(ClientPlayerEntity pl) {
        double ms = 0.1;
        try {
            ms = pl.getAttributeValue(EntityAttributes.MOVEMENT_SPEED);
        } catch (Throwable ignored) {
            try { ms = pl.getMovementSpeed(); } catch (Throwable ignored2) { ms = 0.1; }
        }
        if (!(ms > 0.01) || ms > 5.0) ms = 0.1;
        return ms;
    }
}
