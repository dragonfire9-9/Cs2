package com.cataclysm.disasters.client.entity;

import com.cataclysm.disasters.entity.DebrisEntity;
import com.cataclysm.disasters.entity.HailstoneEntity;
import com.cataclysm.disasters.entity.MeteorEntity;
import com.cataclysm.disasters.entity.VolcanicBombEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Block-model based renderers for debris, meteors, volcanic bombs and hailstones (tumbling, scaled). */
public final class DisasterEntityRenderers {
    private DisasterEntityRenderers() {}

    abstract static class BlockLike<T extends Entity> extends EntityRenderer<T> {
        protected final BlockRenderDispatcher blocks;
        BlockLike(EntityRendererProvider.Context ctx) { super(ctx); blocks = ctx.getBlockRenderDispatcher(); shadowRadius = 0.3f; }
        abstract BlockState state(T e);
        abstract float size(T e);
        int light(T e, int packed) { return packed; }
        float spin() { return 1; }

        @Override
        public void render(T e, float yaw, float pt, PoseStack pose, MultiBufferSource buf, int packed) {
            float s = size(e);
            float t = (e.tickCount + pt) * spin();
            pose.pushPose();
            pose.translate(0, s * 0.5, 0);
            pose.mulPose(Axis.XP.rotationDegrees(t * 11 + e.getId() * 37));
            pose.mulPose(Axis.ZP.rotationDegrees(t * 7 + e.getId() * 13));
            pose.scale(s, s, s);
            pose.translate(-0.5, -0.5, -0.5);
            blocks.renderSingleBlock(state(e), pose, buf, light(e, packed), OverlayTexture.NO_OVERLAY);
            pose.popPose();
            super.render(e, yaw, pt, pose, buf, packed);
        }

        @Override
        public ResourceLocation getTextureLocation(T e) { return TextureAtlas.LOCATION_BLOCKS; }
    }

    public static final class Debris extends BlockLike<DebrisEntity> {
        public Debris(EntityRendererProvider.Context ctx) { super(ctx); }
        @Override BlockState state(DebrisEntity e) { return e.getBlockState(); }
        @Override float size(DebrisEntity e) { return 0.8f; }
        @Override float spin() { return (float) Math.min(3, e().getDeltaMovement().length() * 3 + 0.4); }
        private DebrisEntity current;
        private DebrisEntity e() { return current; }
        @Override public void render(DebrisEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource buf, int packed) { current = e; super.render(e, yaw, pt, pose, buf, packed); }
    }

    public static final class Meteor extends BlockLike<MeteorEntity> {
        public Meteor(EntityRendererProvider.Context ctx) { super(ctx); shadowRadius = 0; }
        @Override BlockState state(MeteorEntity e) { return e.getSize() > 3 ? Blocks.MAGMA_BLOCK.defaultBlockState() : Blocks.BLACKSTONE.defaultBlockState(); }
        @Override float size(MeteorEntity e) { return 0.6f + e.getSize() * 0.55f; }
        @Override int light(MeteorEntity e, int packed) { return LightTexture.FULL_BRIGHT; }
        @Override public void render(MeteorEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource buf, int packed) {
            super.render(e, yaw, pt, pose, buf, packed);
            // incandescent shell
            float s = size(e) * 1.25f;
            pose.pushPose();
            pose.translate(0, size(e) * 0.5, 0);
            pose.mulPose(Axis.YP.rotationDegrees((e.tickCount + pt) * 20));
            pose.scale(s, s, s);
            pose.translate(-0.5, -0.5, -0.5);
            blocks.renderSingleBlock(Blocks.ORANGE_STAINED_GLASS.defaultBlockState(), pose, buf, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        @Override public boolean shouldRender(MeteorEntity e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { return true; }
    }

    public static final class Bomb extends BlockLike<VolcanicBombEntity> {
        public Bomb(EntityRendererProvider.Context ctx) { super(ctx); }
        @Override BlockState state(VolcanicBombEntity e) { return Blocks.MAGMA_BLOCK.defaultBlockState(); }
        @Override float size(VolcanicBombEntity e) { return 0.4f + e.getSize() * 0.35f; }
        @Override int light(VolcanicBombEntity e, int packed) { return LightTexture.FULL_BRIGHT; }
    }

    public static final class Hail extends BlockLike<HailstoneEntity> {
        public Hail(EntityRendererProvider.Context ctx) { super(ctx); shadowRadius = 0.05f; }
        @Override BlockState state(HailstoneEntity e) { return Blocks.PACKED_ICE.defaultBlockState(); }
        @Override float size(HailstoneEntity e) { return 0.08f + e.getSize() * 0.09f; }
    }
}
