package com.cataclysm.disasters.mixin.client;

import com.cataclysm.disasters.client.fx.Atmosphere;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Inside a blizzard the mod's own snow replaces vanilla rain (which would otherwise fall in warm biomes). */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void nd$hideRain(LightTexture light, float pt, double x, double y, double z, CallbackInfo ci) {
        if (Atmosphere.suppressVanillaRain) ci.cancel();
    }

    @Inject(method = "tickRain", at = @At("HEAD"), cancellable = true)
    private void nd$hideSplashes(Camera camera, CallbackInfo ci) {
        if (Atmosphere.suppressVanillaRain) ci.cancel();
    }
}
