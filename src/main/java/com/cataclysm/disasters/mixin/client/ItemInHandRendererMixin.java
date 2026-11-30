package com.cataclysm.disasters.mixin.client;

import com.cataclysm.disasters.client.anim.RemoteAnimator;
import com.cataclysm.disasters.client.render.RemoteHandAccess;
import com.cataclysm.disasters.client.render.RemoteRenderer;
import com.cataclysm.disasters.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the vanilla first-person presentation while the Disaster Remote is held: the custom rig renders
 * both arms and the device; the vanilla off-hand is hidden while the left hand takes part in an animation.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin implements RemoteHandAccess {
    @Shadow private float mainHandHeight;
    @Shadow private float oMainHandHeight;
    @Unique private ItemStack nd$lastRemote = ItemStack.EMPTY;

    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void nd$renderRemote(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swing, ItemStack stack,
                                 float equip, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        RemoteAnimator anim = RemoteAnimator.INSTANCE;
        if (hand == InteractionHand.MAIN_HAND) {
            ItemStack held = player.getMainHandItem();
            boolean holding = held.is(ModItems.DISASTER_REMOTE);
            if (holding) nd$lastRemote = held;
            if ((holding || anim.isUnequipping()) && anim.isActive() && !player.isScoping()) {
                RemoteRenderer.renderFirstPerson(player, holding ? held : nd$lastRemote, partialTick, pose, buffers, light);
                ci.cancel();
            } else if (holding) {
                ci.cancel(); // first frame before the equip clip starts
            }
        } else if (anim.leftHandBusy() || (anim.isActive() && player.getMainHandItem().is(ModItems.DISASTER_REMOTE) && stack.isEmpty())) {
            ci.cancel();
        }
    }

    @Override
    public void nd$resetMainHand() {
        mainHandHeight = 0;
        oMainHandHeight = 0;
    }
}
