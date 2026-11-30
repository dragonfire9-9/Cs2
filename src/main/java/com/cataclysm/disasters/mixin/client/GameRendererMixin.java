package com.cataclysm.disasters.mixin.client;

import com.cataclysm.disasters.client.fx.Atmosphere;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Earthquake / eruption / tornado camera shake applied with the hurt-bob transform. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "bobHurt", at = @At("HEAD"))
    private void nd$shake(PoseStack pose, float pt, CallbackInfo ci) {
        Atmosphere.applyShake(pose, pt);
    }
}
