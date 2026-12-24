package dev.sd_dt.aimcore;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 瞄准计时：准星对准白名单生物时开始计时，松开后保留 1.5s 显示。
 * 记录按「实体 UUID」和「实体类型」分别保存最优成绩，持久化到 config/aimcore/aim-records.json。
 *
 * 从 azusa 的 AimTimerHud 迁移，去掉了对 AzusaConfigs / AzusaSounds / malilib 的依赖。
 */
public final class AimTimerHud {

    private static final double MAX_DISTANCE = 64.0;
    private static final double MAX_DISTANCE_SQ = 4096.0;
    private static final long HOLD_NANOS = 1_500_000_000L;
    private static final long BEAT_NANOS = 150_000_000L;
    private static final int BEAT_STEPS = 12;
    private static final float TICK_BASE_HZ = 1500.0f;
    private static final float TICK_TOP_HZ = 1995.0f;

    private static final int COLOR_PANEL = 0xA60B0E11;
    private static final int COLOR_ACCENT = 0xFF22E0FF;
    private static final int COLOR_MAIN = 0xFFFFFFFF;
    private static final int COLOR_LABEL = 0xFF8F9AA3;
    private static final int COLOR_OWN_BEST = 0xFF22E0FF;
    private static final int COLOR_TYPE_BEST = 0xFFFFFFFF;

    private static final Map<UUID, Long> BEST_BY_ENTITY = new HashMap<>();
    private static final Map<EntityType<?>, Long> BEST_BY_TYPE = new HashMap<>();
    private static final int MAX_RECORDS = 512;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Path recordFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("aimcore").resolve("aim-records.json");
    }

    private static boolean recordsLoaded;
    private static boolean recordsDirty;
    private static int saveTimer;

    private static Object lastWorld;
    private static UUID targetId;
    private static EntityType<?> targetType;
    private static long startNanos;
    private static long lastBeatNanos;
    private static int beatIndex;
    private static long elapsedMs;
    private static long recordSnapshot;
    private static boolean recordBroken;

    private static long holdUntilNanos;
    private static long heldMs;
    private static UUID heldId;
    private static EntityType<?> heldType;

    private static Set<EntityType<?>> exactTypes = Set.of();
    private static List<String> keywords = List.of();
    private static final Map<EntityType<?>, Boolean> MATCH_CACHE = new HashMap<>();
    private static int whitelistSignature = Integer.MIN_VALUE;

    /**
     * 按 Identifier 找 EntityType。
     * 不用 findTypeById(id) —— 那是 fabric 对 Registry 的扩展方法，
     * 编译需要 fabric-registry-sync，这里用标准迭代避开来。
     */
    private static EntityType<?> findTypeById(Identifier id) {
        if (id == null) return null;
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            if (id.equals(BuiltInRegistries.ENTITY_TYPE.getKey(type))) return type;
        }
        return null;
    }

    /** 准星当前指向的实体类型（不做白名单过滤），供界面「添加当前瞄准的生物」使用 */
    public static EntityType<?> lastAimedType = null;

    private AimTimerHud() {}

    /** 只做射线检测，不过滤白名单 */
    private static Entity raycastAny(Minecraft client) {
        if (client.player == null || client.level == null) return null;
        Player player = client.player;
        Vec3 start = player.getEyePosition(1.0f);
        Vec3 dir = player.getViewVector(1.0f);
        Vec3 end = start.add(dir.scale(MAX_DISTANCE));
        AABB search = player.getBoundingBox().inflate(MAX_DISTANCE).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(
                player, start, end, search,
                e -> e != player && !e.isSpectator() && e.isAlive() && e instanceof LivingEntity,
                MAX_DISTANCE_SQ);
        return hit == null ? null : hit.getEntity();
    }

    // ------------------------------------------------------------------ 渲染

    public static void render(GuiGraphicsExtractor ctx, Minecraft client) {
        if (client == null) return;

        // 准星指向的类型由 tickCache() 在 tick 里更新（20 次/秒），
        // 这里不再每帧做一次 64 格射线 —— 144fps 下那是纯浪费。

        CrosshairConfig cfg = CrosshairConfig.get();
        if (!cfg.aimTimerEnabled) {
            clearAll();
            return;
        }

        loadRecords();

        if (client.level == null) {
            if (lastWorld != null) {
                lastWorld = null;
                clearAll();
                saveRecords();
                return;
            }
            clearAll();
            return;
        }
        if (client.player == null || client.gui.screen() != null || client.gui.hud.isHidden()) {
            clearAll();
            return;
        }
        if (client.level != lastWorld) {
            lastWorld = client.level;
            clearAll();
        }

        ensureWhitelist();

        long now = System.nanoTime();
        Entity target = findTarget(client);
        if (target == null) {
            endLock(now);
            drawHeld(ctx, client, now);
            return;
        }

        if (targetId == null || !targetId.equals(target.getUUID())) {
            commitRecord();
            targetId = target.getUUID();
            targetType = target.getType();
            startNanos = now;
            lastBeatNanos = now;
            beatIndex = 0;
            elapsedMs = 0L;
            holdUntilNanos = 0L;
            recordSnapshot = Math.max(
                    BEST_BY_ENTITY.getOrDefault(targetId, 0L),
                    BEST_BY_TYPE.getOrDefault(targetType, 0L));
            recordBroken = recordSnapshot <= 0L;
            if (cfg.aimTimerSound) playLockOn();
        }

        elapsedMs = (now - startNanos) / 1_000_000L;

        if (cfg.aimTimerSound) {
            while (now - lastBeatNanos >= BEAT_NANOS) {
                lastBeatNanos += BEAT_NANOS;
                playTick(tickPitch(beatIndex), 0.4f);
                beatIndex++;
            }
            if (!recordBroken && elapsedMs > recordSnapshot) {
                recordBroken = true;
                playRecordBreak();
            }
        } else {
            recordBroken = recordBroken || elapsedMs > recordSnapshot;
        }

        draw(ctx, client, elapsedMs, targetId, targetType);
    }

    private static float tickPitch(int index) {
        int step = Math.floorMod(index, BEAT_STEPS);
        float hz = TICK_BASE_HZ + (TICK_TOP_HZ - TICK_BASE_HZ) * (float) step / 11.0f;
        return hz / TICK_BASE_HZ;
    }

    // ------------------------------------------------------------------ 音效

    private static void playLockOn() {
        play(AimCoreSounds.AIM_LOCK_ON, 1.0f, 0.55f);
    }

    private static void playTick(float pitch, float volume) {
        play(AimCoreSounds.AIM_TICK, volume, pitch);
    }

    private static void playRecordBreak() {
        play(AimCoreSounds.AIM_RECORD_BREAK, 1.0f, 0.65f);
    }

    private static void play(net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> ref,
                             float volume, float pitch) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.player == null || ref == null) return;
            mc.player.playSound(ref.value(), volume, pitch);
        } catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------------ 记录

    /** 每 tick 更新「准星当前指向的实体类型」，供界面里的「添加当前瞄准的生物」使用 */
    public static void tickCache(Minecraft client) {
        if (client == null) return;
        try {
            Entity aimed = raycastAny(client);
            lastAimedType = (aimed == null) ? null : aimed.getType();
        } catch (Throwable ignored) {}
    }

    /**
     * 手动往白名单里加一条。
     *   纯数字      → 按实体类型编号（raw id）反查
     *   含冒号      → 完整标识符，先校验存在
     *   其余        → 关键词：中文名 / 英文片段 / 玩家名（模糊匹配）
     */
    public static String addEntry(String raw) {
        CrosshairConfig cfg = CrosshairConfig.get();
        if (cfg.aimTimerEntities == null) cfg.aimTimerEntities = new ArrayList<String>();
        String t = raw == null ? "" : raw.strip();
        if (t.isEmpty()) return "输入为空";
        String lower = t.toLowerCase(Locale.ROOT);

        if (lower.matches("\\d{1,6}")) {
            EntityType<?> type = typeByRawId(Integer.parseInt(lower));
            if (type == null) return "没有编号为 " + lower + " 的实体类型";
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            String token = id == null ? lower : id.toString();
            if (cfg.aimTimerEntities.contains(token)) return "已在白名单: " + token;
            cfg.aimTimerEntities.add(token);
            cfg.save();
            return "已添加: " + token + "（编号 " + lower + "）";
        }

        if (lower.contains(":")) {
            Identifier id = Identifier.tryParse(lower);
            if (id == null) return "标识符格式不对: " + t;
            EntityType<?> type = findTypeById(id);
            if (type == null) return "没有这个实体: " + t;
            String token = id.toString();
            if (cfg.aimTimerEntities.contains(token)) return "已在白名单: " + token;
            cfg.aimTimerEntities.add(token);
            cfg.save();
            return "已添加: " + token;
        }

        for (String s : cfg.aimTimerEntities) {
            if (s != null && s.equalsIgnoreCase(t)) return "已在白名单: " + t;
        }
        cfg.aimTimerEntities.add(t);
        cfg.save();
        return "已添加关键词: " + t;
    }

    private static EntityType<?> typeByRawId(int rawId) {
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            if (BuiltInRegistries.ENTITY_TYPE.getId(type) == rawId) return type;
        }
        return null;
    }

    /** 清空全部成绩记录并立即落盘 */
    public static void clearRecords() {
        BEST_BY_ENTITY.clear();
        BEST_BY_TYPE.clear();
        recordsDirty = true;
        saveRecords();
    }

    public static int recordTotal() {
        return BEST_BY_TYPE.size();
    }

    private static void commitRecord() {
        if (targetId == null) return;
        BEST_BY_ENTITY.merge(targetId, elapsedMs, Math::max);
        if (targetType != null) BEST_BY_TYPE.merge(targetType, elapsedMs, Math::max);
        recordsDirty = true;
        if (BEST_BY_ENTITY.size() > MAX_RECORDS) BEST_BY_ENTITY.clear();
        if (BEST_BY_TYPE.size() > MAX_RECORDS) BEST_BY_TYPE.clear();
        targetId = null;
        targetType = null;
    }

    private static void endLock(long now) {
        if (targetId != null) {
            heldMs = elapsedMs;
            heldId = targetId;
            heldType = targetType;
            commitRecord();
            holdUntilNanos = now + HOLD_NANOS;
        }
        recordSnapshot = 0L;
        recordBroken = false;
    }

    private static void drawHeld(GuiGraphicsExtractor ctx, Minecraft client, long now) {
        if (heldId == null) return;
        if (now >= holdUntilNanos) {
            heldId = null;
            heldType = null;
            holdUntilNanos = 0L;
            return;
        }
        draw(ctx, client, heldMs, heldId, heldType);
    }

    private static void clearAll() {
        commitRecord();
        holdUntilNanos = 0L;
        heldId = null;
        heldType = null;
        elapsedMs = 0L;
        recordSnapshot = 0L;
        recordBroken = false;
    }

    // ------------------------------------------------------------------ 目标检测

    private static Entity findTarget(Minecraft client) {
        if ((exactTypes.isEmpty() && keywords.isEmpty())
                || client.player == null || client.level == null) {
            return null;
        }

        Player player = client.player;
        Vec3 start = player.getEyePosition(1.0f);
        Vec3 direction = player.getViewVector(1.0f);
        Vec3 end = start.add(direction.scale(MAX_DISTANCE));
        AABB search = player.getBoundingBox().inflate(MAX_DISTANCE).inflate(1.0);

        EntityHitResult hit = ProjectileUtil.getEntityHitResult(
                player, start, end, search,
                e -> e != player && !e.isSpectator() && e.isAlive() && isListed(e),
                MAX_DISTANCE_SQ);
        if (hit == null) return null;

        // 被方块挡住就不算瞄准
        BlockHitResult blockHit = client.level.clip(new ClipContext(
                start, hit.getLocation(), ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player));
        if (blockHit.getType() != HitResult.Type.MISS) return null;

        return hit.getEntity();
    }

    // ------------------------------------------------------------------ 绘制

    private static void draw(GuiGraphicsExtractor ctx, Minecraft client, long ms, UUID entityId, EntityType<?> type) {
        long ownBest = entityId == null ? 0L : BEST_BY_ENTITY.getOrDefault(entityId, 0L);
        long typeBest = type == null ? 0L : BEST_BY_TYPE.getOrDefault(type, 0L);
        drawPanel(ctx, client, ms, ownBest, typeBest, type);
    }

    /** 设置界面里的位置预览：用示例数据按当前偏移画一遍，方便调位置时直接看到效果 */
    public static void renderPreview(GuiGraphicsExtractor ctx, Minecraft client) {
        if (client == null) return;
        EntityType<?> demo = lastAimedType != null ? lastAimedType : EntityTypes.ZOMBIE;
        drawPanel(ctx, client, 1821L, 1194L, 980L, demo);
    }

    private static void drawPanel(GuiGraphicsExtractor ctx, Minecraft client, long ms, long ownBest, long typeBest,
                                 EntityType<?> type) {
        Font tr = client.font;

        String main = format(ms);
        String ownText = ownBest > 0L ? format(ownBest) : "--";
        String typeText = typeBest > 0L ? format(typeBest) : "--";

        String labelOwn = "最高 ";
        String separator = "  ·  ";
        String labelType = "同种 ";
        String sub = labelOwn + ownText + separator + labelType + typeText;

        // 倒数第二行中文名 / 最后一行英文名（用户要求）
        String cnName = type == null ? "--" : typeNameCn(type);
        String enName = type == null ? "--" : typeNameEn(type);

        int mainWidth = tr.width(main);
        int subWidth = tr.width(sub);
        int nameWidth = Math.max(tr.width(cnName), tr.width(enName));
        int lineH = 9;
        int step = lineH + 2;

        int contentWidth = Math.max(Math.max(mainWidth, subWidth), nameWidth);
        int panelWidth = contentWidth + 12;
        int panelHeight = 5 + step * 4 + 2;

        CrosshairConfig cfg = CrosshairConfig.get();
        int centerX = ctx.guiWidth() / 2 + cfg.aimTimerHudX;
        int centerY = ctx.guiHeight() / 2 + cfg.aimTimerHudY;
        int left = centerX - panelWidth / 2;
        int top = centerY + 13;

        ctx.fill(left, top, left + panelWidth, top + panelHeight, COLOR_PANEL);
        ctx.fill(left, top, left + 2, top + panelHeight, COLOR_ACCENT);

        // 主计时：只画一次带阴影。之前为了「加粗」偏移画了三遍，
        // 结果数字有明显重影（1.821s 看起来糊成一团）。
        int tx = left + 6;
        int ty = top + 5;
        ctx.text(tr, main, tx, ty, COLOR_MAIN, true);

        // 子行：分段着色
        int sx = tx;
        int sy = ty + step;
        sx += drawPlain(ctx, tr, labelOwn, sx, sy, COLOR_LABEL);
        sx += drawPlain(ctx, tr, ownText, sx, sy, COLOR_OWN_BEST);
        sx += drawPlain(ctx, tr, separator, sx, sy, COLOR_LABEL);
        sx += drawPlain(ctx, tr, labelType, sx, sy, COLOR_LABEL);
        drawPlain(ctx, tr, typeText, sx, sy, COLOR_TYPE_BEST);

        // 倒数第二行：实体中文名
        drawPlain(ctx, tr, cnName, tx, ty + step * 2, 0xFFE8E8E8);
        // 最后一行：实体英文名
        drawPlain(ctx, tr, enName, tx, ty + step * 3, COLOR_LABEL);
    }

    /** 实体中文名：走客户端语言表（中文客户端即中文） */
    private static String typeNameCn(EntityType<?> type) {
        try {
            String s = Component.translatable(type.getDescriptionId()).getString();
            if (s != null && !s.isEmpty() && !s.startsWith("entity.")) return s;
        } catch (Throwable ignored) {}
        return typeNameEn(type);
    }

    /**
     * 实体英文名：用注册 id 的 path（zombie / wither_skeleton …）还原成
     * "Zombie" / "Wither Skeleton"。这样不依赖客户端语言也能给英文名。
     */
    static String typeNameEn(EntityType<?> type) {
        if (type == null) return "--";
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        String path = id == null ? "" : id.getPath();
        if (path.isEmpty()) return String.valueOf(type);
        StringBuilder sb = new StringBuilder(path.length());
        boolean upper = true;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '_') {
                sb.append(' ');
                upper = true;
            } else {
                sb.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            }
        }
        return sb.toString();
    }

    private static int drawPlain(GuiGraphicsExtractor ctx, Font tr, String text, int x, int y, int color) {
        ctx.text(tr, text, x, y, color, true);
        return tr.width(text);
    }

    private static String format(long ms) {
        return String.format(Locale.ROOT, "%.3fs", (double) ms / 1000.0);
    }

    // ------------------------------------------------------------------ 白名单

    private static void ensureWhitelist() {
        List<String> list = CrosshairConfig.get().aimTimerEntities;
        int key = list == null ? 0 : list.hashCode();
        if (key == whitelistSignature) return;
        whitelistSignature = key;

        Set<EntityType<?>> exact = new HashSet<>();
        List<String> fuzzy = new ArrayList<>();

        if (list != null) {
            for (String raw : list) {
                String token = raw == null ? "" : raw.strip();
                if (token.isEmpty()) continue;
                if (token.indexOf(':') >= 0) {
                    Identifier id = Identifier.tryParse(token.toLowerCase(Locale.ROOT));
                    EntityType<?> type = id == null ? null : findTypeById(id);
                    if (type != null) {
                        exact.add(type);
                        continue;
                    }
                }
                fuzzy.add(token.toLowerCase(Locale.ROOT));
            }
        }

        exactTypes = Set.copyOf(exact);
        keywords = List.copyOf(fuzzy);
        MATCH_CACHE.clear();
    }

    private static boolean isWhitelisted(EntityType<?> type) {
        if (type == null) return false;
        if (exactTypes.contains(type)) return true;
        if (keywords.isEmpty()) return false;
        // 玩家类型不参与关键词模糊匹配：它的路径是 "player"，任何含 a/e/r 的关键词
        // 都会把「所有玩家」放进白名单（用户输 "a" 时全场玩家都触发瞄准特效）。
        // 玩家只认「完整名字精确匹配」，见 isListed。
        if (type == EntityTypes.PLAYER) return false;

        Boolean cached = MATCH_CACHE.get(type);
        if (cached != null) return cached;

        String translated;
        try {
            translated = Component.translatable(type.getDescriptionId()).getString().toLowerCase(Locale.ROOT);
        } catch (Throwable t) {
            translated = "";
        }
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        String path = id == null ? "" : id.getPath().toLowerCase(Locale.ROOT);

        boolean result = false;
        for (String keyword : keywords) {
            if (translated.contains(keyword) || path.contains(keyword)) {
                result = true;
                break;
            }
        }
        MATCH_CACHE.put(type, result);
        return result;
    }

    private static boolean isListed(Entity entity) {
        if (isWhitelisted(entity.getType())) return true;
        if (keywords.isEmpty() || !(entity instanceof Player)) return false;
        // 玩家名改成「精确匹配」：之前是 contains，输 "a" 会把任何名字里带 a 的玩家全算进去
        String name = entity.getName().getString().strip();
        for (String keyword : keywords) {
            if (name.equalsIgnoreCase(keyword)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ 持久化

    public static void tickPersistence() {
        if (!recordsLoaded || !recordsDirty) {
            saveTimer = 0;
            return;
        }
        if (++saveTimer < 600) return;   // 约 30 秒
        saveTimer = 0;
        saveRecords();
    }

    private static void loadRecords() {
        if (recordsLoaded) return;
        recordsLoaded = true;

        Path p = recordFile();
        try {
            if (!Files.exists(p)) return;
            String json = Files.readString(p, StandardCharsets.UTF_8);
            JsonObject root = GSON.fromJson(json, JsonObject.class);
            if (root == null) return;

            if (root.has("entities") && root.get("entities").isJsonObject()) {
                for (var e : root.getAsJsonObject("entities").entrySet()) {
                    try {
                        BEST_BY_ENTITY.put(UUID.fromString(e.getKey()), e.getValue().getAsLong());
                    } catch (RuntimeException ignored) {}
                }
            }
            if (root.has("types") && root.get("types").isJsonObject()) {
                for (var e : root.getAsJsonObject("types").entrySet()) {
                    Identifier id = Identifier.tryParse(e.getKey());
                    if (id == null) continue;
                    EntityType<?> type = findTypeById(id);
                    if (type == null) continue;
                    BEST_BY_TYPE.put(type, e.getValue().getAsLong());
                }
            }
        } catch (Throwable t) {
            System.out.println("[aimcore] 读取瞄准计时记录失败: " + t);
        }
    }

    private static void saveRecords() {
        JsonObject root = new JsonObject();

        JsonObject entities = new JsonObject();
        BEST_BY_ENTITY.forEach((id, ms) -> entities.addProperty(id.toString(), ms));
        JsonObject types = new JsonObject();
        BEST_BY_TYPE.forEach((type, ms) -> {
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (id != null) types.addProperty(id.toString(), ms);
        });

        root.add("entities", entities);
        root.add("types", types);

        try {
            Path p = recordFile();
            Files.createDirectories(p.getParent());
            Files.writeString(p, GSON.toJson(root), StandardCharsets.UTF_8);
            recordsDirty = false;
        } catch (IOException e) {
            System.out.println("[aimcore] 保存瞄准计时记录失败: " + e);
        }
    }

    /** 把准星当前指向的实体类型加入白名单，返回加入的 id；无目标返回 null */
    public static String addAimedTypeToWhitelist() {
        EntityType<?> type = lastAimedType;
        if (type == null) return null;
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        if (id == null) return null;
        String sid = id.toString();

        CrosshairConfig cfg = CrosshairConfig.get();
        if (cfg.aimTimerEntities == null) cfg.aimTimerEntities = new ArrayList<>();
        if (!cfg.aimTimerEntities.contains(sid)) {
            cfg.aimTimerEntities.add(sid);
            cfg.save();
        }
        whitelistSignature = Integer.MIN_VALUE;   // 强制下次重算
        return sid;
    }

    /** 提供给界面：某个类型的中文名 */
    public static String typeDisplayName(EntityType<?> type) {
        try {
            return Component.translatable(type.getDescriptionId()).getString();
        } catch (Throwable t) {
            return String.valueOf(type);
        }
    }

    /** 供界面显示：当前白名单条数 */
    public static int whitelistSize() {
        ensureWhitelist();
        return exactTypes.size() + keywords.size();
    }

    // ------------------------------------------------------------------ 白名单条目编辑

    /** 白名单原始条目（可直接改字符串，改完记得调 saveConfig()） */
    public static List<String> entries() {
        CrosshairConfig cfg = CrosshairConfig.get();
        if (cfg.aimTimerEntities == null) cfg.aimTimerEntities = new ArrayList<>();
        return cfg.aimTimerEntities;
    }

    /** 删除第 index 条 */
    public static String removeEntry(int index) {
        List<String> list = entries();
        if (index < 0 || index >= list.size()) return "条目不存在";
        String removed = list.remove(index);
        CrosshairConfig.get().save();
        whitelistSignature = Integer.MIN_VALUE;
        return "已删除: " + removed;
    }

    /** 重命名 / 改写第 index 条（空字符串视为删除） */
    public static String renameEntry(int index, String value) {
        List<String> list = entries();
        if (index < 0 || index >= list.size()) return "条目不存在";
        String v = value == null ? "" : value.strip();
        if (v.isEmpty()) return removeEntry(index);
        list.set(index, v);
        CrosshairConfig.get().save();
        whitelistSignature = Integer.MIN_VALUE;
        return "已改为: " + v;
    }

    /** 只改内存、不落盘（输入框逐字编辑用），离开界面时统一 save */
    public static void setEntryRaw(int index, String value) {
        List<String> list = entries();
        if (index < 0 || index >= list.size()) return;
        list.set(index, value == null ? "" : value);
        whitelistSignature = Integer.MIN_VALUE;
    }

    /** 把内存里的白名单落盘 */
    public static void saveConfig() {
        CrosshairConfig.get().save();
        whitelistSignature = Integer.MIN_VALUE;
    }

    /** 在末尾追加一条（不做校验，界面里的「添加」走 addEntry） */
    public static void addRaw(String value) {
        if (value == null || value.isBlank()) return;
        entries().add(value.strip());
        CrosshairConfig.get().save();
        whitelistSignature = Integer.MIN_VALUE;
    }

    /**
     * 条目在界面里的显示文字。
     *   含冒号且能解析成实体 → 中文名 (id)
     *   其余 → 原样
     */
    public static String entryLabel(String token) {
        if (token == null) return "";
        String t = token.strip();
        if (t.indexOf(':') >= 0) {
            Identifier id = Identifier.tryParse(t.toLowerCase(Locale.ROOT));
            EntityType<?> type = id == null ? null : findTypeById(id);
            if (type != null) return typeNameCn(type) + " (" + t + ")";
        }
        return t;
    }

    /** 供界面显示：记录条数 */
    public static int recordCount() {
        loadRecords();
        return BEST_BY_ENTITY.size() + BEST_BY_TYPE.size();
    }
}
