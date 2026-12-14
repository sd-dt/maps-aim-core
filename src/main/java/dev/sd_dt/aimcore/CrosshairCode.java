package dev.sd_dt.aimcore;

import java.util.Locale;

/**
 * Map AimCore 专属准星分享码。
 *
 * 格式：macmc-XXXXXXXXXXXXXX（前缀 + 14 个字符，参数部分 14 字符 &lt; 16）
 * 载体：81 位紧凑位流 → base64url（6 位/字符，14 字符 = 84 位容量）。
 *
 * 位布局（LSB 优先串联）：
 *   style 3 | dot 1 | tShape 1 | outlineMode 2 | outlineWidth 3 | dynamicSpread 1
 *   alpha 5 | color(555) 15 | outlineColor(555) 15
 *   length 8(0.5 步进) | thickness 8(0.1 步进) | gap 8(0.5 步进)
 *   dotSize 5(0.5 步进) | spreadScale 6(0.1 步进)
 *   refHeight 3（参考高度索引，见 H_REFS；尺寸单位是「CS 像素 @ 该高度」）
 *
 * 只编码「外形」相关参数：开关类（启用/隐藏原版/自动关别的模组）与灵敏度、瞄准计时、
 * CS 移动都不在分享范围内 —— 那些属于个人环境设置，不是准星外观。
 */
public final class CrosshairCode {

    public static final String PREFIX = "macmc-";
    private static final int BODY_LEN = 14;
    private static final int BITS = 84;

    /** 参考高度表：尺寸单位是「CS 像素 @ 这个屏幕高度」，0 = 关闭换算（按 GUI 像素） */
    private static final int[] H_REFS = {1080, 960, 1200, 1440, 2160, 720, 0};

    private static final String ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

    private CrosshairCode() {}

    // ------------------------------------------------------------------ 编码

    public static String encode() {
        return encode(CrosshairConfig.get());
    }

    public static String encode(CrosshairConfig cfg) {
        BitWriter w = new BitWriter();

        w.put(clamp(cfg.style, 0, 7), 3);
        w.put(cfg.dot ? 1 : 0, 1);
        w.put(cfg.tShape ? 1 : 0, 1);
        w.put(clamp(cfg.outlineMode, 0, 3), 2);
        w.put(clamp(cfg.outlineWidth, 0, 7), 3);
        w.put(cfg.dynamicSpread ? 1 : 0, 1);

        int alpha5 = clamp((cfg.alpha * 31 + 127) / 255, 0, 31);
        w.put(alpha5, 5);
        putRgb555(w, cfg.color);
        putRgb555(w, cfg.outlineColor);

        w.put(clamp(Math.round(cfg.length * 2f), 0, 255), 8);
        w.put(clamp(Math.round((cfg.thickness - 0.1f) / 0.1f), 0, 255), 8);
        w.put(clamp(Math.round(cfg.gap * 2f), 0, 255), 8);
        w.put(clamp(Math.round((cfg.dotSize - 0.5f) / 0.5f), 0, 31), 5);
        w.put(clamp(Math.round((cfg.spreadScale - 0.1f) / 0.1f), 0, 63), 6);
        w.put(refIndex(cfg.refHeight), 3);

        StringBuilder sb = new StringBuilder(PREFIX);
        for (int i = 0; i < BODY_LEN; i++) {
            sb.append(ALPHABET.charAt(w.get(i * 6, 6)));
        }
        return sb.toString();
    }

    private static void putRgb555(BitWriter w, int argb) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        w.put((r * 31 + 127) / 255, 5);
        w.put((g * 31 + 127) / 255, 5);
        w.put((b * 31 + 127) / 255, 5);
    }

    private static int refIndex(int h) {
        for (int i = 0; i < H_REFS.length; i++) if (H_REFS[i] == h) return i;
        return 0;   // 不在表内 → 1080
    }

    // ------------------------------------------------------------------ 解码

    /** 导入分享码：成功返回 null，失败返回给用户看的原因 */
    public static String decode(String raw) {
        String body = normalize(raw);
        if (body == null) return "格式不对，应以 " + PREFIX + " 开头，后面 14 个字符";

        long[] words = new long[2];
        for (int i = 0; i < BODY_LEN; i++) {
            int v = ALPHABET.indexOf(body.charAt(i));
            if (v < 0) return "第 " + (i + 1) + " 个字符 '" + body.charAt(i) + "' 不在分享码字母表里";
            for (int b = 0; b < 6; b++) {
                if (((v >>> b) & 1) != 0) {
                    int pos = i * 6 + b;
                    if (pos < 64) words[0] |= 1L << pos;
                    else words[1] |= 1L << (pos - 64);
                }
            }
        }

        BitReader r = new BitReader(words);
        CrosshairConfig cfg = CrosshairConfig.get();

        try {
            cfg.style = r.get(3);
            cfg.dot = r.get(1) != 0;
            cfg.tShape = r.get(1) != 0;
            cfg.outlineMode = r.get(2);
            cfg.outlineWidth = r.get(3);
            cfg.dynamicSpread = r.get(1) != 0;

            int alpha5 = r.get(5);
            cfg.alpha = alpha5 * 255 / 31;
            cfg.color = 0xFF000000 | rgb555(r.get(5), r.get(5), r.get(5));
            cfg.outlineColor = 0xFF000000 | rgb555(r.get(5), r.get(5), r.get(5));

            cfg.length = r.get(8) * 0.5f;
            cfg.thickness = 0.1f + r.get(8) * 0.1f;
            cfg.gap = r.get(8) * 0.5f;
            cfg.dotSize = 0.5f + r.get(5) * 0.5f;
            cfg.spreadScale = 0.1f + r.get(6) * 0.1f;
            int hIdx = r.get(3);
            if (hIdx < H_REFS.length) cfg.refHeight = H_REFS[hIdx];
        } catch (RuntimeException e) {
            return "分享码内容不完整";
        }

        cfg.clamp();
        cfg.save();
        return null;
    }

    private static int rgb555(int r5, int g5, int b5) {
        int r = r5 * 255 / 31;
        int g = g5 * 255 / 31;
        int b = b5 * 255 / 31;
        return (r << 16) | (g << 8) | b;
    }

    /** 去掉空白与前缀，做长度/字母表校验；不合规返回 null */
    private static String normalize(String raw) {
        if (raw == null) return null;
        String s = raw.strip();
        if (s.isEmpty()) return null;
        if (s.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
            s = s.substring(PREFIX.length());
        } else if (s.regionMatches(true, 0, "macmc", 0, 5)) {
            s = s.substring(5);
        }
        s = s.strip();
        while (s.startsWith("-") || s.startsWith("_")) s = s.substring(1);
        if (s.length() != BODY_LEN) return null;
        return s;
    }

    /** 用户输入是否像一个分享码（界面里给个提示用） */
    public static boolean looksLikeCode(String raw) {
        return normalize(raw) != null;
    }

    public static String describe() {
        return PREFIX + String.join("", java.util.Collections.nCopies(BODY_LEN, "X"))
                + String.format(Locale.ROOT, "（前缀 + %d 字符 = %d 位）", BODY_LEN, BITS);
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    // ------------------------------------------------------------------ 位流

    private static final class BitWriter {
        private final long[] words = new long[4];
        private int pos = 0;

        void put(int value, int n) {
            for (int i = 0; i < n; i++) {
                if (((value >>> i) & 1) != 0) {
                    int p = pos + i;
                    words[p >>> 6] |= 1L << (p & 63);
                }
            }
            pos += n;
        }

        int get(int start, int n) {
            int v = 0;
            for (int i = 0; i < n; i++) {
                int p = start + i;
                if (((words[p >>> 6] >>> (p & 63)) & 1L) != 0) v |= 1 << i;
            }
            return v;
        }
    }

    private static final class BitReader {
        private final long[] words;
        private int pos = 0;

        BitReader(long[] words) { this.words = words; }

        int get(int n) {
            int v = 0;
            for (int i = 0; i < n; i++) {
                int p = pos + i;
                long word = (p >>> 6) < words.length ? words[p >>> 6] : 0L;
                if (((word >>> (p & 63)) & 1L) != 0) v |= 1 << i;
            }
            pos += n;
            return v;
        }
    }
}
