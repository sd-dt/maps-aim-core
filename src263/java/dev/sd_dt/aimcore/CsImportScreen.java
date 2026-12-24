package dev.sd_dt.aimcore;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 导入 CS2 准星。
 * 支持两种输入：
 *  1) 控制台命令串：cl_crosshairsize 2; cl_crosshairthickness 0.5; ...
 *  2) Share Code：CSGO-xxxxx-xxxxx-xxxxx-xxxxx-xxxxx
 *
 * 注意：CS2 与 Minecraft 的像素密度不同，换算为近似映射，导入后仍可手动微调。
 */
public class CsImportScreen extends Screen {

    private static final int MAX_CONTENT_WIDTH = 420;
    private static final int ROW_H = 24;
    private static final int CTRL_H = 20;

    private final Screen parent;
    private final CrosshairConfig cfg = CrosshairConfig.get();

    private int contentWidth;
    private int left;
    private EditBox input;
    private String status = "支持：cl_crosshair* 命令 / prosettings 参数表 / CSGO- Share Code";

    public CsImportScreen(Screen parent) {
        super(Component.literal("导入 CS2 准星"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        contentWidth = Math.min(MAX_CONTENT_WIDTH, Math.max(200, width - 16));
        left = (width - contentWidth) / 2;

        int y = 48;

        input = new EditBox(this.font, left, y, contentWidth, CTRL_H, Component.empty());
        input.setMaxLength(2048);
        input.setValue("");
        addRenderableWidget(input);
        y += ROW_H;

        addRenderableWidget(Button.builder(Component.literal("应用"), b -> apply())
                .pos(left, y).size(150, CTRL_H).build());
        addRenderableWidget(Button.builder(Component.literal("返回"), b -> {
            if (this.minecraft != null) this.minecraft.setScreenAndShow(parent);
        }).pos(left + contentWidth - 150, y).size(150, CTRL_H).build());
        y += ROW_H;

        // 预设示例
        addRenderableWidget(Button.builder(Component.literal("填入 donk 参数"), b -> {
            input.setValue("Style: Static Cross\nLength: 2\nThickness: 2\nGap: 1\n"
                    + "Dot: No\nOutline: No\nRed: 0\nGreen: 255\nBlue: 144\nOpacity: 255");
            status = "已填入 donk 的准星参数，点「应用」";
        }).pos(left, y).size(150, CTRL_H).build());
        y += ROW_H;
    }

    private void apply() {
        String raw = input.getValue() == null ? "" : input.getValue().trim();
        if (raw.isEmpty()) { status = "输入为空"; return; }

        try {
            String upper = raw.toUpperCase(Locale.ROOT);
            if (upper.startsWith("CSGO-")) {
                // Share Code 是大小写敏感的 base-57 编码，必须原样传进去
                status = applyShareCode(raw);
            } else if (raw.startsWith("CS") && raw.length() >= 44 && !raw.contains("-")) {
                status = "这是 CS2 2026-09 之后的新格式（CS 开头 44 字符）。"
                        + "本模组目前只解 CSGO- 旧格式（v3），新格式请用页面下方参数表输入。";
                return;
            } else if (!raw.contains("cl_") && !raw.contains(":") && !raw.contains("=")
                    && raw.length() > 20 && !raw.contains(" ")) {
                // prosettings 那串 base64 是它自己的内部编码，不是游戏能识别的格式
                status = "这串是 prosettings 的内部编码（base64），CS2 不认识。"
                        + "请改用页面上方的参数表：Length / Thickness / Gap / Dot / Red / Green / Blue / Opacity。";
                return;
            } else {
                Map<String, String> kv = parseCommands(raw);
                if (kv.isEmpty()) { status = "未识别到参数"; return; }
                status = applyCommands(kv);
            }
            cfg.save();
        } catch (Throwable t) {
            status = "解析失败: " + String.valueOf(t);
        }
    }

    /**
     * 支持三种输入：
     *   1) cl_crosshairsize 2; cl_crosshairthickness 2;
     *   2) Length: 2 / Thickness: 2   （prosettings 参数表）
     *   3) len=2 thick=2 gap=1        （简写）
     * 统一转成小写 key 的 map。
     */
    private static Map<String, String> parseCommands(String raw) {
        Map<String, String> kv = new HashMap<>();

        // 先按分号/换行切，再处理 "Key: Value" 这种表格式
        for (String part : raw.split("[;\\n\\r]+")) {
            String line = part.trim();
            if (line.isEmpty()) continue;

            // 表格式：Key: Value
            int colon = line.indexOf(':');
            int eq = line.indexOf('=');
            if (colon > 0) {
                String k = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                String v = line.substring(colon + 1).trim();
                if (!v.isEmpty() && !v.contains("|")) kv.put(k, v);
                continue;
            }
            if (eq > 0) {
                String k = line.substring(0, eq).trim().toLowerCase(Locale.ROOT);
                String v = line.substring(eq + 1).trim();
                if (!v.isEmpty()) kv.put(k, v);
                continue;
            }

            // 空格分隔：cl_crosshairstyle 4
            String[] tok = line.split("\\s+");
            if (tok.length >= 2) {
                kv.put(tok[0].toLowerCase(Locale.ROOT), tok[1]);
            }
        }
        return kv;
    }

    /** 从 map 取值：先找 px 形式的键，再找 cs 命令键 */
    private static String pick(Map<String, String> kv, String pxKey, String csKey) {
        String v = kv.get(pxKey);
        if (v == null) v = kv.get(csKey);
        return v;
    }

    private static boolean boolOf(String v) {
        if (v == null) return false;
        String s = v.trim().toLowerCase(Locale.ROOT);
        return s.equals("yes") || s.equals("true") || s.equals("1") || s.equals("on");
    }

    private String applyCommands(Map<String, String> kv) {
        // 判断输入形态：prosettings 参数表用 px，CS 控制台用相对单位
        boolean hasPx = kv.containsKey("length") || kv.containsKey("thickness") || kv.containsKey("gap");
        StringBuilder sb = new StringBuilder("已应用: ");

        // ---- 样式 ----
        String styleV = kv.get("style");
        if (styleV != null) {
            String sv = styleV.toLowerCase(Locale.ROOT);
            if (sv.contains("dynamic")) cfg.style = 2;
            else if (sv.contains("static")) cfg.style = 0;
            else cfg.style = intOf(kv, "cl_crosshairstyle", 1) >= 3 ? 2 : 0;
        } else {
            int csStyle = intOf(kv, "cl_crosshairstyle", 1);
            cfg.style = (csStyle == 3 || csStyle == 4) ? 2 : 0;
        }
        sb.append("style=").append(cfg.style).append(" ");

        // ---- 长度 ----
        String lenV = pick(kv, "length", "cl_crosshairsize");
        if (lenV != null) {
            float v = num(lenV);
            // px 直接对应；cl_crosshairsize 是相对单位，×2.2 近似到像素
            cfg.length = hasPx || kv.containsKey("length") ? Math.max(0f, v) : Math.max(0f, v * 2.2f);
        }
        sb.append("len=").append(String.format("%.2f", cfg.length)).append(" ");

        // ---- 粗细 ----
        String thV = pick(kv, "thickness", "cl_crosshairthickness");
        if (thV != null) {
            float v = num(thV);
            cfg.thickness = hasPx || kv.containsKey("thickness") ? Math.max(0.1f, v) : Math.max(0.5f, v * 2f);
        }

        // ---- 间隙 ----
        String gapV = pick(kv, "gap", "cl_crosshairgap");
        if (gapV != null) {
            float v = num(gapV);
            cfg.gap = (hasPx || kv.containsKey("gap")) ? Math.max(0f, v) : Math.max(0f, 2f + v * 1.6f);
        }
        sb.append("thick=").append(String.format("%.2f", cfg.thickness))
          .append(" gap=").append(String.format("%.2f", cfg.gap)).append(" ");

        // ---- 中心点 ----
        cfg.dot = boolOf(kv.get("dot")) || boolOf(kv.get("cl_crosshairdot"));
        sb.append("dot=").append(cfg.dot).append(" ");

        // ---- 轮廓 ----
        boolean drawOutline = boolOf(kv.get("outline")) || boolOf(kv.get("cl_crosshair_drawoutline"));
        cfg.outlineMode = drawOutline ? 1 : 0;
        String olV = pick(kv, "outline thickness", "cl_crosshair_outlinethickness");
        cfg.outlineWidth = drawOutline ? Math.max(1, Math.round(olV == null ? 1 : num(olV))) : 0;

        // ---- 颜色 ----
        String rV = kv.get("red"), gV = kv.get("green"), bV = kv.get("blue");
        if (rV == null) rV = kv.get("cl_crosshaircolor_r");
        if (gV == null) gV = kv.get("cl_crosshaircolor_g");
        if (bV == null) bV = kv.get("cl_crosshaircolor_b");

        int rgb;
        if (rV != null && gV != null && bV != null) {
            int rr = (int) num(rV), gg = (int) num(gV), bb = (int) num(bV);
            rgb = ((rr & 0xFF) << 16) | ((gg & 0xFF) << 8) | (bb & 0xFF);
        } else {
            int csColor = intOf(kv, "cl_crosshaircolor", 1);
            rgb = switch (csColor) {
                case 0 -> 0xFF0000;
                case 1 -> 0x00FF00;
                case 2 -> 0xFFFF00;
                case 3 -> 0x0000FF;
                case 4 -> 0x00FFFF;
                case 5 -> 0xFF00FF;
                default -> 0x00FF00;
            };
        }
        cfg.color = 0xFF000000 | (rgb & 0xFFFFFF);

        // ---- 透明度 ----
        String aV = pick(kv, "opacity", "cl_crosshairalpha");
        if (aV == null) aV = kv.get("alpha");
        if (aV != null) cfg.alpha = Math.max(0, Math.min(255, (int) num(aV)));

        // ---- T 形 ----
        String tV = kv.get("t style");
        if (tV != null) cfg.tShape = boolOf(tV);

        // 静态样式不再受 dynamicSpread 影响；这里只按样式本身决定
        cfg.dynamicSpread = false;
        cfg.enabled = true;

        sb.append("rgb=#").append(String.format("%06X", rgb & 0xFFFFFF))
          .append(" alpha=").append(cfg.alpha);
        return sb.toString();
    }

    private static float num(String v) {
        try {
            return Float.parseFloat(v.trim());
        } catch (Exception e) {
            return 0f;
        }
    }

    /**
     * CS2 Share Code 解码（CSGO-xxxxx-xxxxx-xxxxx-xxxxx-xxxxx，格式版本 3）。
     *
     * <p>布局来自对 CS2 {@code minecraft.dll} 的逆向（BValidateCrosshairCode / BApplyCrosshairCode /
     * GetCrosshairCode），不是社区猜测：
     * <ul>
     *   <li>字符集 57 个：{@code ABCDEFGHJKLMNOPQRSTUVWXYZabcdefhijkmnopqrstuvwxyz23456789}
     *       （剔除易混 I l g 0 1，**大小写敏感**——大写化会直接解错）</li>
     *   <li>25 个字符按 base-57 霍纳展开成 18 字节大端整数（144 bit）</li>
     *   <li>byte0 = 校验和 = sum(byte1..15) % 256；byte1 = 版本（CS2 ≥ 3）</li>
     *   <li>byte2 = style(0..3) | recoil&lt;&lt;4 | drawoutline&lt;&lt;5 | dot&lt;&lt;6 | tstyle&lt;&lt;7</li>
     *   <li>byte3..6 = R,G,B,A；byte7 = gap；byte8 = length；byte9 = dynamic_spread_limit</li>
     *   <li>byte10..13 = 小端 dword：splitdist(0..6) | innermod(7..11) | outermod(12..15)
     *       | splitratio(16..22) | thickness(23..27)</li>
     *   <li>byte14..15 = 生成该代码时的屏幕高度（像素单位换算基准）；byte16..17 保留</li>
     * </ul>
     *
     * <p>长度/厚度/间隙在代码里是 **0.1 px 为单位**（thickness 0..31 → 0..3.1 px），
     * 而且是「当时那台机器的屏幕高度」下的像素，所以要按 MC 当前 GUI 高度缩放。
     */
    private String applyShareCode(String code) {
        // 57 字符，大小写敏感（来自 minecraft.dll 的常量表）
        final String ALPHA = "ABCDEFGHJKLMNOPQRSTUVWXYZabcdefhijkmnopqrstuvwxyz23456789";
        final int BASE = 57;

        if (code.length() != 34) return "Share Code 长度应为 34（实际 " + code.length() + "）";
        if (code.charAt(10) != '-' || code.charAt(16) != '-' || code.charAt(22) != '-'
                || code.charAt(28) != '-') {
            return "Share Code 分隔符位置不对（应为 CSGO-XXXXX-XXXXX-XXXXX-XXXXX-XXXXX）";
        }
        String clean = code.substring(5, 10) + code.substring(11, 16) + code.substring(17, 22)
                + code.substring(23, 28) + code.substring(29, 34);
        if (clean.length() != 25) return "Share Code 有效字符数应为 25";

        // base-57 霍纳展开（从最低位字符开始）
        java.math.BigInteger num = java.math.BigInteger.ZERO;
        for (int i = clean.length() - 1; i >= 0; i--) {
            int idx = ALPHA.indexOf(clean.charAt(i));
            if (idx < 0) return "Share Code 含非法字符: " + clean.charAt(i);
            num = num.multiply(java.math.BigInteger.valueOf(BASE))
                    .add(java.math.BigInteger.valueOf(idx));
        }
        byte[] be = num.equals(java.math.BigInteger.ZERO)
                ? new byte[1] : num.toByteArray();
        // 去掉 BigInteger 可能的符号位前导 0，再左补到 18 字节
        int srcOff = (be.length > 18 && be[0] == 0) ? 1 : 0;
        int len = be.length - srcOff;
        byte[] buf = new byte[18];
        int pad = 18 - len;
        if (pad < 0) return "Share Code 超出 18 字节范围";
        System.arraycopy(be, srcOff, buf, pad, len);

        // 校验和 / 版本
        int sum = 0;
        for (int i = 1; i <= 15; i++) sum += buf[i] & 0xFF;
        if ((sum & 0xFF) != (buf[0] & 0xFF)) {
            return "Share Code 校验和不匹配（可能抄错或来自别的格式）";
        }
        int version = buf[1] & 0xFF;
        if (version < 3) return "Share Code 版本 " + version + " 太旧（CS2 要求 ≥ 3）";

        int b2 = buf[2] & 0xFF;
        int style = b2 & 0x0F;
        boolean recoil = (b2 & 0x10) != 0;
        boolean drawOutline = (b2 & 0x20) != 0;
        boolean dot = (b2 & 0x40) != 0;
        boolean tStyle = (b2 & 0x80) != 0;

        int cr = buf[3] & 0xFF, cg = buf[4] & 0xFF, cb = buf[5] & 0xFF, ca = buf[6] & 0xFF;
        int gapRaw = buf[7] & 0xFF;
        int lenRaw = buf[8] & 0xFF;
        int spreadLimit = buf[9] & 0xFF;

        int d = (buf[10] & 0xFF) | ((buf[11] & 0xFF) << 8)
                | ((buf[12] & 0xFF) << 16) | ((buf[13] & 0xFF) << 24);
        int splitDist = d & 0x7F;
        int innerMod = (d >>> 7) & 0x1F;
        int outerMod = (d >>> 12) & 0x0F;
        int splitRatio = (d >>> 16) & 0x7F;
        int thickRaw = (d >>> 23) & 0x1F;

        int screenH = (buf[14] & 0xFF) | ((buf[15] & 0xFF) << 8);

        // CS2 的 length / gap / thickness 就是「生成代码那台机器分辨率下的物理像素」
        // （donk：length 2 / thickness 2 / gap 1，screen_height 960），换分辨率时 CS2 按
        // cl_crosshair_screen_height 等比缩放（960 下 2px → 1440 下 3px）。
        // 所以这里原样存像素、把 screen_height 记进 refHeight，缩放交给 CrosshairRenderer。
        cfg.refHeight = screenH > 0 ? screenH : 1080;
        // CS 的 style：0/1 = 默认（1 静态），2 = 经典动态，3 = 经典静态，4 = 经典（动态，默认），5 = 旧版
        boolean dynamic = (style == 0 || style == 2 || style == 4 || style == 5);
        boolean dotOnly = lenRaw == 0;

        cfg.length = Math.max(0f, Math.min(64f, lenRaw));
        cfg.thickness = Math.max(0.1f, Math.min(16f, Math.max(1, thickRaw)));
        cfg.gap = Math.max(0f, Math.min(64f, gapRaw));
        cfg.dotSize = Math.max(0.5f, Math.min(16f, Math.max(1, thickRaw)));
        cfg.dot = dot;
        cfg.tShape = tStyle;
        cfg.style = dotOnly ? (dynamic ? 3 : 1) : (dynamic ? 2 : 0);
        cfg.dynamicSpread = dynamic;
        cfg.outline = drawOutline;
        cfg.outlineMode = drawOutline ? 1 : 0;
        cfg.outlineWidth = drawOutline ? 1 : 0;
        cfg.alpha = ca == 0 ? 255 : (ca & 0xFF);
        cfg.color = 0xFF000000 | ((cr & 0xFF) << 16) | ((cg & 0xFF) << 8) | (cb & 0xFF);
        cfg.spreadScale = dynamic ? Math.max(0.1f, Math.min(6f, 1.0f + splitRatio / 100f)) : 1.0f;
        cfg.enabled = true;
        cfg.clamp();

        return String.format(
                "Share Code v%d 解析成功: style=%d%s len=%.1f thick=%.1f gap=%.1f dot=%s "
                        + "outline=%s rgb=#%02X%02X%02X splitdist=%d ratio=%.2f",
                version, style, dynamic ? "(动态)" : "(静态)", cfg.length, cfg.thickness, cfg.gap,
                cfg.dot, cfg.outline, cr, cg, cb, splitDist, splitRatio / 100.0);
    }

    private static int intOf(Map<String, String> kv, String key, int def) {
        try {
            String v = kv.get(key);
            return v == null ? def : (int) Float.parseFloat(v);
        } catch (Exception e) {
            return def;
        }
    }

    private static float floatOf(Map<String, String> kv, String key, float def) {
        try {
            String v = kv.get(key);
            return v == null ? def : Float.parseFloat(v);
        } catch (Exception e) {
            return def;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        ctx.centeredText(this.font, this.title, this.width / 2, 16, 0xFFFFFFFF);

        int ty = 48 + ROW_H + ROW_H + ROW_H + 6;
        ctx.text(this.font, Component.literal("输入："), left, ty, 0xFFAAAAAA);
        ty += 12;
        for (String line : wrap(status, 46)) {
            ctx.text(this.font, Component.literal(line), left, ty, 0xFFDDDDDD);
            ty += 11;
        }
    }

    private static String[] wrap(String s, int perLine) {
        if (s == null) return new String[0];
        int n = (s.length() + perLine - 1) / perLine;
        String[] out = new String[Math.max(1, n)];
        for (int i = 0; i < out.length; i++) {
            int a = i * perLine;
            int b = Math.min(s.length(), a + perLine);
            out[i] = s.substring(a, b);
        }
        return out;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        if (this.minecraft != null) this.minecraft.setScreenAndShow(parent);
    }
}
