package dev.sd_dt.aimcore;

import java.lang.reflect.Method;

/**
 * Oleland（io.github.kelemiao.oleland）本地沙盒兼容。
 *
 * <p>沙盒世界里 Oleland 把客户端接到它自己的内置服务器（SandboxServer）。
 * 本模组的 CS 移动模型在该世界里继续生效时，离开沙盒回到真实服务器（TSL/SURV）
 * 会被踢：「收到了包含非法玩家移动的数据包」（multiplayer.disconnect.invalid_player_movement，
 * 见 logs/latest.log 2026-12-23 23:23:42 与 23:38:03 两次都发生在 Sandbox left 后 2 秒内）。
 * 因此沙盒接管期间自动停用 CS 移动（交回原版物理），退出沙盒后自动恢复。
 *
 * <p>用反射调用 Oleland 的 <code>SandboxSession.isSandboxInCharge()</code>：
 * 没装 Oleland 时静静返回 false，aimcore 不产生对 Oleland 的编译期依赖。
 */
public final class OlelandCompat {

    private static boolean lookedUp = false;
    private static Method inSandboxInCharge = null;

    private OlelandCompat() {}

    /** 当前是否正处在 Oleland 的本地沙盒世界里（沙盒服务器接管中）。 */
    public static boolean inSandbox() {
        try {
            if (!lookedUp) {
                lookedUp = true;
                Class<?> c = Class.forName("io.github.kelemiao.oleland.sandbox.SandboxSession");
                inSandboxInCharge = c.getMethod("isSandboxInCharge");
            }
            if (inSandboxInCharge != null) {
                return Boolean.TRUE.equals(inSandboxInCharge.invoke(null));
            }
        } catch (Throwable t) {
            inSandboxInCharge = null;
        }
        return false;
    }
}
