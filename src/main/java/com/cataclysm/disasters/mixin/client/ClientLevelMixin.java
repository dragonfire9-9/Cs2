package com.cataclysm.disasters.mixin.client;

import com.cataclysm.disasters.client.fx.Atmosphere;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Storm darkening of the sky and clouds, plus lightning illumination. */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
    @Inject(method = "getSkyColor", at = @At("RETURN"), cancellable = true)
    private void nd$sky(Vec3 pos, float pt, CallbackInfoReturnable<Vec3> cir) {
        float d = Atmosphere.skyDark, f = Atmosphere.flash;
        if (d < 0.01f && f < 0.01f && Atmosphere.fogBlend < 0.01f) return;
        Vec3 c = cir.getReturnValue();
        double k = 1 - d * 0.8;
        double b = Atmosphere.fogBlend * 0.6;
        double r = (c.x * (1 - b) + Atmosphere.fogR * b) * k + f * 0.7, g = (c.y * (1 - b) + Atmosphere.fogG * b) * k + f * 0.7, bl = (c.z * (1 - b) + Atmosphere.fogB * b) * k + f * 0.75;
        cir.setReturnValue(new Vec3(r, g, bl));
    }

    @Inject(method = "getCloudColor", at = @At("RETURN"), cancellable = true)
    private void nd$clouds(float pt, CallbackInfoReturnable<Vec3> cir) {
        float d = Atmosphere.skyDark;
        if (d < 0.01f && Atmosphere.flash < 0.01f) return;
        Vec3 c = cir.getReturnValue();
        double k = 1 - d * 0.75;
        cir.setReturnValue(new Vec3(c.x * k * 0.95 + Atmosphere.flash * 0.6, c.y * k * 0.97 + Atmosphere.flash * 0.6, c.z * k + Atmosphere.flash * 0.65));
    }
}
