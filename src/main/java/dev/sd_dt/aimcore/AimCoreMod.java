package dev.sd_dt.aimcore;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.gui.DrawContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

public class AimCoreMod implements ClientModInitializer {
    public static final String MOD_ID = "aimcore";
    public static final String MOD_NAME = "Map AimCore";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_NAME);

    @Override
    public void onInitializeClient() {
        // 触发音效注册（静态字段初始化）
        try { AimCoreSounds.init(); LOGGER.info("[aimcore] sounds registered"); }
        catch (Throwable t) { LOGGER.warn(String.format("[aimcore] sound register failed: %s", String.valueOf(t))); }

        CrosshairConfig cfg = CrosshairConfig.get();
        LOGGER.info("[aimcore] crosshair loaded enabled={} style={} len={} thick={} gap={}",
                cfg.enabled, cfg.style, cfg.length, cfg.thickness, cfg.gap);

        registerHudHook();
        registerTickHook();
        try { AimCoreKeys.register(); }
        catch (Throwable t) { LOGGER.warn(String.format("[aimcore] keybinding register failed: %s", String.valueOf(t))); }
        disableOtherCrosshairMods();
    }

    /**
     * 启动时把 aimcore 的灵敏度换算结果套用到 Minecraft 设置。
     * 否则每次启动 MC 都会回到 options.txt 里的旧值。
     */
    private static void autoApplySensitivity() {
        try {
            CrosshairConfig cfg = CrosshairConfig.get();
            double mcSens = SensitivityCalc.toMinecraft(cfg.sensGroup, cfg.sensValue);
            net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
            if (mc != null && mc.options != null) {
                mc.options.getMouseSensitivity().setValue(mcSens);
                net.minecraft.client.option.GameOptions opts = mc.options;
                opts.write();
                LOGGER.info(String.format("[aimcore] 已套用灵敏度 %.3f（组=%s 值=%.2f DPI=%d）",
                        mcSens, SensitivityCalc.groupName(cfg.sensGroup), cfg.sensValue, cfg.sensDpi));
            }
        } catch (Throwable t) {
            LOGGER.warn(String.format("[aimcore] auto apply sensitivity failed: %s", String.valueOf(t)));
        }
    }

    /**
     * 关闭其它准星模组：改写它们的配置文件。
     * 目前支持 DynamicCrosshair（config/dynamiccrosshair.json5 的 dynamicCrosshair 开关）。
     */
    private static void disableOtherCrosshairMods() {
        CrosshairConfig cfg = CrosshairConfig.get();
        if (!cfg.autoDisableOthers) return;
        try {
            java.nio.file.Path cfgDir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
            java.nio.file.Path p = cfgDir.resolve("dynamiccrosshair.json5");
            if (java.nio.file.Files.exists(p)) {
                String t = java.nio.file.Files.readString(p, java.nio.charset.StandardCharsets.UTF_8);
                String n = t.replace("\"dynamicCrosshair\": true", "\"dynamicCrosshair\": false");
                if (!n.equals(t)) {
                    java.nio.file.Files.writeString(p, n, java.nio.charset.StandardCharsets.UTF_8);
                    LOGGER.info("[aimcore] 已关闭 DynamicCrosshair（写入 config/dynamiccrosshair.json5）");
                } else {
                    LOGGER.info("[aimcore] DynamicCrosshair 已是关闭状态");
                }
            }
        } catch (Throwable t) {
            LOGGER.warn(String.format("[aimcore] auto-disable failed: %s", String.valueOf(t)));
        }
    }

    /**
     * 反射注册 ClientTickEvents.END_CLIENT_TICK。
     * HUD 回调在 Screen 打开时不触发，界面按钮注入必须靠 tick。
     */
    private static void registerTickHook() {
        try {
            Class<?> iface = Class.forName("net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents$EndTick");
            Object event = Class.forName("net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents")
                    .getField("END_CLIENT_TICK").get(null);

            InvocationHandler h = new InvocationHandler() {
                @Override
                public Object invoke(Object proxy, Method method, Object[] args) {
                    try {
                        CrosshairRenderer.tickInject();
                    } catch (Throwable t) {
                        LOGGER.warn(String.format("[aimcore] tick error: %s", String.valueOf(t)));
                    }
                    return null;
                }
            };
            Object listener = Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, h);

            Method register = null;
            for (Method m : event.getClass().getMethods()) {
                if (m.getName().equals("register") && m.getParameterCount() == 1) { register = m; break; }
            }
            if (register == null) { LOGGER.warn("[aimcore] tick register not found"); return; }
            register.setAccessible(true);
            register.invoke(event, listener);
            LOGGER.info("[aimcore] ClientTickEvents registered via reflection");
        } catch (Throwable t) {
            LOGGER.warn(String.format("[aimcore] ClientTickEvents failed: %s", String.valueOf(t)));
        }
    }

    /**
     * 用反射 + 动态代理注册 fabric-api 的 HudRenderCallback。
     * mixin 在本环境不加载，这是唯一的 HUD 渲染入口。
     */
    private static void registerHudHook() {
        try {
            Class<?> cbClass = Class.forName("net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback");
            java.lang.reflect.Field eventField = cbClass.getField("EVENT");
            eventField.setAccessible(true);
            Object event = eventField.get(null);

            InvocationHandler handler = new InvocationHandler() {
                @Override
                public Object invoke(Object proxy, Method method, Object[] args) {
                    String n = method.getName();
                    if (n.equals("onHudRender")) {
                        try {
                            if (args != null && args.length >= 1 && args[0] instanceof DrawContext) {
                                DrawContext dc = (DrawContext) args[0];
                                CrosshairRenderer.render(dc);
                                try { AimTimerHud.render(dc, net.minecraft.client.MinecraftClient.getInstance()); }
                                catch (Throwable ignored) {}
                            }
                        } catch (Throwable t) {
                            LOGGER.warn(String.format("[aimcore] render error: %s", String.valueOf(t)));
                        }
                        return null;
                    }
                    if (n.equals("equals")) return Boolean.valueOf(proxy == (args == null ? null : args[0]));
                    if (n.equals("hashCode")) return Integer.valueOf(System.identityHashCode(proxy));
                    if (n.equals("toString")) return "aimcore-hud-hook";
                    return null;
                }
            };

            Object listener = Proxy.newProxyInstance(
                    cbClass.getClassLoader(),
                    new Class<?>[]{cbClass},
                    handler);

            Method register = null;
            for (Method m : event.getClass().getMethods()) {
                if (m.getName().equals("register") && m.getParameterCount() == 1) {
                    register = m;
                    break;
                }
            }
            if (register == null) {
                LOGGER.warn("[aimcore] HudRenderCallback.register not found");
                return;
            }
            register.setAccessible(true);
            register.invoke(event, listener);
            CrosshairRenderer.externalHook = true;
            LOGGER.info("[aimcore] HudRenderCallback registered via reflection");
        } catch (Throwable t) {
            LOGGER.warn(String.format("[aimcore] HudRenderCallback reflection failed: %s", String.valueOf(t)));
        }
    }
}
