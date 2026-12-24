package dev.sd_dt.aimcore;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.resources.Identifier;

/**
 * 瞄准计时的音效。ogg 与 sounds.json 从 azusa 迁移（assets/aimcore/sounds/）。
 * 静态字段在类首次被访问时完成注册，AimCoreMod 初始化时主动调用 init() 触发。
 */
public final class AimCoreSounds {

    public static final Holder.Reference<SoundEvent> AIM_LOCK_ON = reg("aim_lock_on");
    public static final Holder.Reference<SoundEvent> AIM_TICK = reg("aim_tick");
    public static final Holder.Reference<SoundEvent> AIM_RECORD_BREAK = reg("aim_record_break");

    private AimCoreSounds() {}

    private static Holder.Reference<SoundEvent> reg(String name) {
        Identifier id = Identifier.fromNamespaceAndPath("aimcore", name);
        return Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, id,
                SoundEvent.createVariableRangeEvent(id));
    }

    /** 空方法，仅用于触发类初始化（注册） */
    public static void init() {
        // no-op
    }

    public static SoundEvent value(Holder.Reference<SoundEvent> ref) {
        return ref.value();
    }
}
