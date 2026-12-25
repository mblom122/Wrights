package com.wrights.block;

import com.wrights.WrightsMod;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> TYPES = DeferredRegister.create(Registries.PARTICLE_TYPE, WrightsMod.MOD_ID);

    /** A splinter that comes loose from the Resonance Crystal a Crystal Generator burns. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> CRYSTAL_SPLINTER = TYPES.register("crystal_splinter", () -> new SimpleParticleType(false));

    /** The same from the amethyst it burns: darker, in the colour of amethyst as it is found. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> AMETHYST_SPLINTER = TYPES.register("amethyst_splinter", () -> new SimpleParticleType(false));

    private ModParticles() {
    }
}
