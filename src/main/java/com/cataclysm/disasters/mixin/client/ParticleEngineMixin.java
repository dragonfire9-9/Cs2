package com.cataclysm.disasters.mixin.client;

import com.cataclysm.disasters.client.fx.SoftParticles;
import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.config.DisasterConfig;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a disaster is active, vanilla's pixel-mosaic large smoke (hundreds of burning blocks emit it during a
 * wildfire) is re-routed into the soft volumetric smoke system so the whole scene shares one look.
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void nd$softSmoke(ParticleOptions options, double x, double y, double z, double vx, double vy, double vz, CallbackInfoReturnable<Particle> cir) {
        if (options != ParticleTypes.LARGE_SMOKE || ClientDisasterState.DISASTERS.isEmpty() || !DisasterConfig.get().softParticles) return;
        SoftParticles.spawn(SoftParticles.Kind.SMOKE, x, y, z, vx, vy + 0.03, vz, 0.45f);
        cir.setReturnValue(null);
    }
}
