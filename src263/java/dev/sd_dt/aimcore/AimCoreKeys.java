package dev.sd_dt.aimcore;

import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;

import java.lang.reflect.Method;

/**
 * 可改键位（26.3 / SDL scancode 版）。
 */
public final class AimCoreKeys {

    public static final String TRANSLATION_KEY = "key.aimcore.open_menu";

    private static KeyMapping openMenu;
    private static boolean registerTried = false;
    private static boolean prevDown = false;

    private AimCoreKeys() {}

    public static synchronized void register() {
        if (registerTried) return;
        registerTried = true;
        try {
            KeyMapping kb = new KeyMapping(TRANSLATION_KEY, InputConstants.Type.KEYBOARD,
                    InputConstants.KEY_F8, KeyMapping.Category.MISC);
            boolean ok = false;
            try {
                Class<?> helper = Class.forName(
                        "net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper");
                for (Method m : helper.getMethods()) {
                    if (m.getName().equals("registerKeyMapping") && m.getParameterCount() == 1) {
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
    public static boolean consumeOpenPressed(Minecraft mc) {
        if (mc == null) return false;
        if (openMenu == null) return consumeFallbackF8(mc);

        boolean down;
        try {
            down = openMenu.isDown();
        } catch (Throwable t) {
            return false;
        }
        boolean edge = down && !prevDown;
        prevDown = down;
        return edge && mc.gui.screen() == null;
    }

    /** 没有注册成功时的兜底：直接读物理 F8（SDL 键盘状态） */
    private static boolean consumeFallbackF8(Minecraft mc) {
        boolean down;
        try {
            down = InputConstants.isKeyDown(InputConstants.KEY_F8);
        } catch (Throwable t) {
            return false;
        }
        boolean edge = down && !prevDown;
        prevDown = down;
        return edge && mc.gui.screen() == null;
    }

    /** 当前绑定键的可读名称（显示在设置界面里） */

    public static String boundKeyName() {
        try {
            if (openMenu != null) return openMenu.getTranslatedKeyMessage().getString();
        } catch (Throwable ignored) {
        }
        return "F8";
    }
}
