package com.cataclysm.disasters.client.render;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.client.anim.BonePose;
import com.cataclysm.disasters.client.anim.GeoModel;
import com.cataclysm.disasters.client.anim.RemoteAnimator;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.resources.PlayerSkin;

import java.util.Map;

/**
 * Renders the animated first-person rig (both arms with the player's skin, the device, its depressible
 * button, LEDs and live screen) and the static device for inventory / third-person / dropped contexts.
 */
public final class RemoteRenderer implements BuiltinItemRendererRegistry.DynamicItemRenderer {
    public static final ResourceLocation TEXTURE = NaturalDisasters.id("textures/item/disaster_remote.png");
    public static final RemoteRenderer INSTANCE = new RemoteRenderer();

    private RemoteRenderer() {}

    /** First-person entry point (called from the ItemInHandRenderer mixin in camera space). */
    public static void renderFirstPerson(AbstractClientPlayer player, ItemStack stack, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        RemoteAnimator anim = RemoteAnimator.INSTANCE;
        GeoModel model = anim.model();
        Map<String, BonePose> poses = anim.update(player.getViewYRot(partialTick), player.getViewXRot(partialTick));
        boolean leftHanded = player.getMainArm() == HumanoidArm.LEFT;
        PlayerSkin skin = player.getSkin();
        boolean slim = skin.model() == PlayerSkin.Model.SLIM;
        ResourceLocation skinTex = skin.texture();

        pose.pushPose();
        if (leftHanded) pose.scale(-1, 1, 1);
        // inertia: lagging sway (rotation about the camera) and a slight translation
        pose.translate(anim.swayX * 0.004f, -anim.swayY * 0.004f, 0);
        pose.mulPose(Axis.YP.rotationDegrees(anim.swayX * 0.35f));
        pose.mulPose(Axis.XP.rotationDegrees(anim.swayY * 0.35f));

        float pulse = (float) (0.55 + 0.45 * Math.sin(anim.ledPulse));
        int dimLight = light;
        boolean rightSleeve = player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);
        boolean leftSleeve = player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
        float time = anim.ledPulse / 3f;

        model.render(pose, name -> {
            BonePose p = poses.get(name);
            if (slim && (name.equals("right_arm") || name.equals("left_arm"))) {
                BonePose s = p == null ? new BonePose() : new BonePose().set(p);
                s.sx *= 0.78f;
                return s;
            }
            return p;
        }, new GeoModel.BoneRenderer() {
            @Override public VertexConsumer consumer(GeoModel.Bone b) {
                return switch (b.texture) {
                    case "skin" -> buffers.getBuffer(RenderType.entityCutoutNoCull(skinTex));
                    case "skin_overlay" -> buffers.getBuffer(RenderType.entityTranslucent(skinTex));
                    default -> buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
                };
            }
            @Override public boolean skip(GeoModel.Bone b) {
                if (b.name.equals("right_sleeve") && !rightSleeve) return true;
                if (b.name.equals("left_sleeve") && !leftSleeve) return true;
                if (player.isInvisible() && b.texture.startsWith("skin")) return true;
                return false;
            }
            @Override public int light(GeoModel.Bone b) {
                if (b.name.equals("leds")) return LightTexture.FULL_BRIGHT;
                if (b.name.equals("screen") && anim.screenPower > 0.2f) return LightTexture.FULL_BRIGHT;
                return dimLight;
            }
            @Override public int color(GeoModel.Bone b) {
                if (b.name.equals("leds")) {
                    int a = (int) (255 * (anim.screenPower > 0 ? pulse : 0.25f));
                    int c = Math.max(80, a);
                    return 0xFF000000 | c << 16 | c << 8 | c;
                }
                return 0xFFFFFFFF;
            }
            @Override public void afterBone(GeoModel.Bone b, PoseStack ps) {
                if (b.name.equals("screen")) {
                    ps.pushPose();
                    float x0 = b.pivot.x - 1.8f, y1 = b.pivot.y + 3.3f, z = b.pivot.z + 0.945f;
                    ps.translate(x0 / 16f, y1 / 16f, z / 16f);
                    float s = (3.6f / 16f) / DeviceScreen.W;
                    ps.scale(s, -s, s);
                    DeviceScreen.draw(ps, buffers, stack, anim.screenPower, anim.screenFlash, time);
                    ps.popPose();
                }
            }
        });
        pose.popPose();
    }

    // ------------------------------------------------------------------ item contexts (GUI, third person, ground)

    private static final GeoModel.PoseSource STATIC = new GeoModel.PoseSource() {
        private BonePose cancel;
        @Override public BonePose get(String bone) {
            if (!bone.equals("device")) return null;
            if (cancel == null) {
                var dev = RemoteAnimator.INSTANCE.model().bone("device");
                cancel = new BonePose();
                cancel.rx = -dev.rotation.x; cancel.ry = -dev.rotation.y; cancel.rz = -dev.rotation.z;
            }
            return cancel;
        }
    };

    @Override
    public void render(ItemStack stack, ItemDisplayContext mode, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        GeoModel model = RemoteAnimator.INSTANCE.model();
        GeoModel.Bone device = model.bone("device");
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        float scale = mode == ItemDisplayContext.GUI ? 1.75f : 1.6f;
        pose.scale(scale, scale, scale);
        if (mode == ItemDisplayContext.GUI) pose.mulPose(Axis.ZP.rotationDegrees(-12));
        pose.translate(-device.pivot.x / 16f, -device.pivot.y / 16f, -device.pivot.z / 16f);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        PoseStack local = pose;
        // render only the device subtree
        renderSubtree(device, local, vc, light);
        pose.popPose();
    }

    private void renderSubtree(GeoModel.Bone b, PoseStack pose, VertexConsumer vc, int light) {
        pose.pushPose();
        GeoModel.applyBoneTransform(pose, b, STATIC.get(b.name));
        int l = b.name.equals("leds") ? LightTexture.FULL_BRIGHT : light;
        for (GeoModel.Cube c : b.cubes) GeoModel.renderCube(pose.last(), vc, c, l, 0xFFFFFFFF);
        for (GeoModel.Bone child : b.children) renderSubtree(child, pose, vc, light);
        pose.popPose();
    }

    static Minecraft mc() { return Minecraft.getInstance(); }
}
