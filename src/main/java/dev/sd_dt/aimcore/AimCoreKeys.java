package dev.sd_dt.aimcore;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;

/**
 * 可改键位。
 *
 * 之前 F8 是 GLFW 硬编码直读，所以「可视化键位」之类的模组看不到、也改不了。
 * 现在注册成真正的 KeyBinding（走 fabric-key-binding-api 的 KeyBindingHelper，
 * 用反射调用 —— 那个 API 的 jar 里是 intermediary 名，编译期无法直接绑定），
 * 于是它会出现在原版「按键设置」里，也能被键位模组读到并改绑。
 *
 * 注册失败（fabric api 缺失等）时退化回 GLFW 硬读 F8，功能不至于没有。
 */
public final class AimCoreKeys {

    public static final String TRANSLATION_KEY = "key.aimcore.open_menu";

    private static KeyBinding openMenu;
    private static boolean registerTried = false;
    private static boolean prevDown = false;

    private AimCoreKeys() {}

    public static synchronized void register() {
        if (registerTried) return;
        registerTried = true;
        try {
            KeyBinding kb = new KeyBinding(TRANSLATION_KEY, InputUtil.Type.KEYSYM,
                    GLFW.GLFW_KEY_F8, KeyBinding.Category.MISC);
            boolean ok = false;
            try {
                Class<?> helper = Class.forName(
                        "net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper");
                for (Method m : helper.getMethods()) {
                    if (m.getName().equals("registerKeyBinding") && m.getParameterCount() == 1) {
                        m.invoke(null, kb);
                        ok = true;
                        break;
                    }
                }
            } catch (Throwable ignored) {
            }
            openMenu = kb;
            System.out.println(String.format("[aimcore] 键位 %s 已注册（fabric api=%s）",
                    TRANSLATION_KEY, ok ? "是" : "否，退化为硬读 F8"));
        } catch (Throwable t) {
            openMenu = null;
            System.out.println(String.format("[aimcore] 键位注册失败，退化为硬读 F8: %s",
                    String.valueOf(t)));
        }
    }

    /**
     * 本 tick 是否「刚按下」打开键。调用方每 tick 调一次即可（内部做边沿检测）。
     */
    public static boolean consumeOpenPressed(MinecraftClient mc) {
        if (mc == null) return false;
        if (openMenu == null) return consumeFallbackF8(mc);

        boolean down;
        try {
            down = openMenu.isPressed();
        } catch (Throwable t) {
            return false;
        }
        boolean edge = down && !prevDown;
        prevDown = down;
        return edge && mc.currentScreen == null;
    }

    /** 没有注册成功时的兜底：直接读物理 F8 */
    private static boolean consumeFallbackF8(MinecraftClient mc) {
        boolean down;
        try {
            long win = mc.getWindow().getHandle();
            down = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_F8) == GLFW.GLFW_PRESS;
        } catch (Throwable t) {
            return false;
        }
        boolean edge = down && !prevDown;
        prevDown = down;
        return edge && mc.currentScreen == null;
    }

    /** 当前绑定键的可读名称（显示在设置界面里） */
    public static String boundKeyName() {
        try {
            if (openMenu != null) return openMenu.getBoundKeyLocalizedText().getString();
        } catch (Throwable ignored) {
        }
        return "F8";
    }
}
