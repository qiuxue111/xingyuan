package com.mikutwinblades.registry;

import com.mikutwinblades.MikuTwinBladesMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, MikuTwinBladesMod.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> THROW_RIGHT = register("throw_right");
    public static final DeferredHolder<SoundEvent, SoundEvent> THROW_LEFT = register("throw_left");
    public static final DeferredHolder<SoundEvent, SoundEvent> BLADE_HIT = register("blade_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> BLADE_CATCH = register("blade_catch");

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(MikuTwinBladesMod.id(name)));
    }

    private ModSounds() {
    }
}
