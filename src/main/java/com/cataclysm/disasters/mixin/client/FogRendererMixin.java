package com.cataclysm.disasters.mixin.client;

import com.cataclysm.disasters.client.fx.Atmosphere;
import com.cataclysm.disasters.config.DisasterConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.level.material.FogType;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Disaster-driven fog density and colour (whiteouts, dust walls, ash clouds, rain curtains). */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
    @Shadow private static float fogRed;
    @Shadow private static float fogGreen;
    @Shadow private static float fogBlue;

    @Inject(method = "setupFog", at = @At("TAIL"))
    private static void nd$fog(Camera camera, FogRenderer.FogMode mode, float renderDistance, boolean thick, float pt, CallbackInfo ci) {
        if (!DisasterConfig.get().atmosphericFog || camera.getFluidInCamera() != FogType.NONE) return;
        float k = Atmosphere.fogScale;
        if (k >= 0.995f) return;
        float end = RenderSystem.getShaderFogEnd() * k;
        // Dense disasters (whiteouts, dust walls) pull the fog start in close; mild ones keep mid-range contrast
        // so distant funnels and plumes stay readable as silhouettes.
        float startFrac = Mth.lerp(Mth.clamp((1 - k) / 0.6f, 0, 1), 0.45f, 0.02f);
        float start = mode == FogRenderer.FogMode.FOG_SKY ? 0 : Math.min(RenderSystem.getShaderFogStart(), end * startFrac);
        RenderSystem.setShaderFogStart(start);
        RenderSystem.setShaderFogEnd(Math.max(6f, end));
    }

    @Inject(method = "setupColor", at = @At("TAIL"))
    private static void nd$color(Camera camera, float pt, ClientLevel level, int renderDistance, float bossDarken, CallbackInfo ci) {
        if (!DisasterConfig.get().atmosphericFog || camera.getFluidInCamera() != FogType.NONE) return;
        float b = Atmosphere.fogBlend;
        float dark = 1 - Atmosphere.skyDark * 0.5f;
        if (b < 0.01f && Atmosphere.skyDark < 0.01f && Atmosphere.flash < 0.01f) return;
        float bright = level.getSkyDarken(pt);
        fogRed = (fogRed * (1 - b) + Atmosphere.fogR * bright * b) * dark + Atmosphere.flash * 0.6f;
        fogGreen = (fogGreen * (1 - b) + Atmosphere.fogG * bright * b) * dark + Atmosphere.flash * 0.6f;
        fogBlue = (fogBlue * (1 - b) + Atmosphere.fogB * bright * b) * dark + Atmosphere.flash * 0.65f;
        RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0.0F);
    }
}
