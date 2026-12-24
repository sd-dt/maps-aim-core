package dev.sd_dt.aimcore;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.Vec3d;

/**
 * CS 风格移动（纯客户端）—— 严格版：**不改变任何速度**。
 *
 * 为什么砍掉了 MineHop 那套 sv_gravity / sv_jump_impulse / sv_airaccelerate：
 *   - 这些参数本质是改速度（跳跃冲量 290 units 换算后是原版 0.42 的 7 倍），
 *     服务端一校验就是位移不符，第三方服务器会直接判定作弊。
 *   - 因此这里只保留两条「不改速度、只改节奏」的路：
 *       1) 连跳（bhop）：落地帧自动触发原版跳跃输入
 *       2) 空中转向：把水平速度的方向朝输入方向旋转，**模长保持不变**
 *
 * 跳跃必须走真实按键状态（mc.options.jumpKey.setPressed），
 * 因为客户端每 tick 会把 PlayerInput 发给服务端；直接 setVelocity 会导致
 * 「客户端跳了、服务端没收到跳」→ 拉回。
 */
public final class CsMovement {

    private static boolean weHoldJump = false;
    private static long lastJumpMs = 0L;

    private CsMovement() {}

    public static void tick(MinecraftClient mc) {
        CrosshairConfig cfg = CrosshairConfig.get();
        if (!cfg.csMovement) {
            releaseJumpIfOurs(mc);
            releaseForwardIfOurs(mc);
            return;
        }
        // Oleland 本地沙盒世界：自动停用 CS 移动逻辑（与 CsTravelMixin 共用同一判定）
        if (OlelandCompat.inSandbox()) {
            releaseJumpIfOurs(mc);
            releaseForwardIfOurs(mc);
            return;
        }
        ClientPlayerEntity p = mc == null ? null : mc.player;
        if (p == null || mc.world == null) {
            releaseJumpIfOurs(mc);
            releaseForwardIfOurs(mc);
            return;
        }
        // 只排除创造「飞行」——创造模式在跑跳时一样应该受 CS 移动模型影响
        boolean flying = false;
        try { flying = p.getAbilities().flying; } catch (Throwable ignored) {}
        if (p.isSpectator() || flying || p.hasVehicle()
                || p.isUsingRiptide() || p.isGliding() || p.isSwimming()
                || p.isTouchingWater()) {
            releaseJumpIfOurs(mc);
            releaseForwardIfOurs(mc);
            return;
        }

        // ---- 1) 连跳：交给原版 ----
        // 1.20.5+ 原版自己就支持「按住跳跃键连续起跳」，本模组不再合成跳跃键，
        // 也不再提供开关（用户实测原版连跳够用，按钮已删）。
        // 这里只保证「不是我们按下的」状态一定被释放，避免旧版本残留把跳跃键卡住。
        releaseJumpIfOurs(mc);

        // ---- 2) 空中：不合成任何方向键 ----
        // 真实的 Source 空中模型是这样的：
        //   · 空中没有任何水平摩擦 → 松开所有键，速度与方向一格不变（动量自己就保住了）
        //   · 空中加速只能发生在「按着方向键」时（AirAccelerate 顺着 wishdir 补投影）
        // 所以「自动按住 W」既不必要，也会凭空多加速度（CS 里松开键是不加速的）。
        // 之前那套「把速度朝准星方向旋转」也一并删掉：CS 里没有这种牵引。
        releaseForwardIfOurs(mc);

        if (cfg.disableSprint) p.setSprinting(false);
    }

    /**
     * 跳跃键的「物理」按下状态（GLFW 直读）。
     *
     * 不能读 mc.options.jumpKey.isPressed()：那是我们自己会改写的状态，
     * 用来判断玩家真实按键会变成自问自答。
     */
    private static boolean jumpPhysicallyHeld(MinecraftClient mc) {
        if (mc == null || mc.options == null) return false;
        try {
            String bound = mc.options.jumpKey.getBoundKeyTranslationKey();
            net.minecraft.client.util.InputUtil.Key key =
                    net.minecraft.client.util.InputUtil.fromTranslationKey(bound);
            long win = mc.getWindow().getHandle();
            if (key.getCategory() == net.minecraft.client.util.InputUtil.Type.MOUSE) {
                return org.lwjgl.glfw.GLFW.glfwGetMouseButton(win, key.getCode())
                        == org.lwjgl.glfw.GLFW.GLFW_PRESS;
            }
            return net.minecraft.client.util.InputUtil.isKeyPressed(mc.getWindow(), key.getCode());
        } catch (Throwable t) {
            return false;
        }
    }

    private static void setJumpPressed(MinecraftClient mc, boolean pressed) {
        try {
            mc.options.jumpKey.setPressed(pressed);
        } catch (Throwable ignored) {}
    }

    private static boolean weHoldForward = false;

    /** 玩家是否真的按着某个方向键（GLFW 直读，绕开我们自己合成的按键状态） */
    private static boolean physicallyMoving(MinecraftClient mc) {
        if (mc == null || mc.options == null) return true;
        return physicallyDown(mc, mc.options.forwardKey)
                || physicallyDown(mc, mc.options.backKey)
                || physicallyDown(mc, mc.options.leftKey)
                || physicallyDown(mc, mc.options.rightKey);
    }

    private static boolean physicallyDown(MinecraftClient mc, net.minecraft.client.option.KeyBinding kb) {
        try {
            net.minecraft.client.util.InputUtil.Key key =
                    net.minecraft.client.util.InputUtil.fromTranslationKey(kb.getBoundKeyTranslationKey());
            long win = mc.getWindow().getHandle();
            if (key.getCategory() == net.minecraft.client.util.InputUtil.Type.MOUSE) {
                return org.lwjgl.glfw.GLFW.glfwGetMouseButton(win, key.getCode())
                        == org.lwjgl.glfw.GLFW.GLFW_PRESS;
            }
            return net.minecraft.client.util.InputUtil.isKeyPressed(mc.getWindow(), key.getCode());
        } catch (Throwable t) {
            return true;
        }
    }

    private static void setForwardPressed(MinecraftClient mc, boolean pressed) {
        try {
            mc.options.forwardKey.setPressed(pressed);
        } catch (Throwable ignored) {}
    }

    /** 只释放我们自己合成的「前进」，玩家物理按着前进时不动 */
    private static void releaseForwardIfOurs(MinecraftClient mc) {
        if (!weHoldForward) return;
        weHoldForward = false;
        try {
            if (mc == null || mc.options == null) return;
            if (physicallyDown(mc, mc.options.forwardKey)) return;
            mc.options.forwardKey.setPressed(false);
        } catch (Throwable ignored) {}
    }

    /**
     * 只释放「我们自己按下」的跳跃键，而且必须先确认玩家物理按键没按着 ——
     * 否则会把玩家自己按住的空格给松掉（按键状态只在事件里更新，松了就不会自己回来）。
     */
    private static void releaseJumpIfOurs(MinecraftClient mc) {
        if (!weHoldJump) return;
        weHoldJump = false;
        try {
            if (mc == null || mc.options == null) return;
            String bound = mc.options.jumpKey.getBoundKeyTranslationKey();
            net.minecraft.client.util.InputUtil.Key key =
                    net.minecraft.client.util.InputUtil.fromTranslationKey(bound);
            if (net.minecraft.client.util.InputUtil.isKeyPressed(mc.getWindow(), key.getCode())) return;
            mc.options.jumpKey.setPressed(false);
        } catch (Throwable ignored) {}
    }

    private static boolean hasMoveInput(ClientPlayerEntity p) {
        try {
            var in = p.input.playerInput;
            return in.forward() || in.backward() || in.left() || in.right();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 供 HUD 显示当前水平速度（格/tick） */
    public static double horizontalSpeed(ClientPlayerEntity p) {
        if (p == null) return 0;
        Vec3d v = p.getVelocity();
        return Math.sqrt(v.x * v.x + v.z * v.z);
    }

    public static void reset() {
        weHoldJump = false;
        weHoldForward = false;
        lastJumpMs = 0L;
    }
}
