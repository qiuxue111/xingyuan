package com.mikutwinblades.registry;

import com.mikutwinblades.MikuTwinBladesMod;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, MikuTwinBladesMod.MOD_ID);

    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> MIKU_NOTE =
            PARTICLES.register("miku_note", () -> new SimpleParticleType(true));

    private ModParticles() {
    }
}
