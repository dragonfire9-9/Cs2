package com.cataclysm.disasters.client.anim;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.client.gui.DisasterControlScreen;
import com.cataclysm.disasters.registry.ModItems;
import com.cataclysm.disasters.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * First-person animation state machine for the Disaster Remote. Plays the Blockbench clips, cross-fades
 * between them, fires timeline events (sounds, screen power, opening the interface) and adds spring-damped
 * inertia from camera motion.
 */
public final class RemoteAnimator {
    public enum State { HIDDEN, EQUIP, IDLE, PRESS, HOLD, RELEASE, INSPECT, ACTIVATE, UNEQUIP }

    public static final RemoteAnimator INSTANCE = new RemoteAnimator();
    private static final float BLEND = 0.16f;

    private GeoModel model;
    private Map<String, AnimationClip> clips;
    private State state = State.HIDDEN;
    private AnimationClip clip;
    private float time, prevTime;
    private final Map<String, BonePose> current = new HashMap<>();
    private final Map<String, BonePose> clipPose = new HashMap<>();
    private final Map<String, BonePose> blendFrom = new HashMap<>();
    private float blendT = 1f;
    private long lastNanos;
    private State queued;
    private boolean menuOpened;
    // designator: a held button fires at the crosshair when the finger bottoms out, a tap opens the wheel
    private boolean useDown, pressDecided, pressFires, fired;
    private int chargeType = -1;
    private Runnable unequipDone = () -> {};

    // visual state for renderer
    public float screenPower;   // 0..1 boot/backlight
    public float screenFlash;   // activation flash
    public float ledPulse;
    // inertia
    private float lastYaw, lastPitch;
    public float swayX, swayY, swayVX, swayVY;

    private RemoteAnimator() {}

    public void reload() {
        model = GeoModel.load(NaturalDisasters.id("geo/disaster_remote.geo.json"));
        clips = AnimationClip.load(NaturalDisasters.id("animations/disaster_remote.animation.json"));
        NaturalDisasters.LOG.info("Loaded Disaster Remote rig: {} bones, {} animations", model.bones.size(), clips.size());
    }

    public GeoModel model() { if (model == null) reload(); return model; }
    public State state() { return state; }

    public boolean isActive() { return state != State.HIDDEN; }
    public boolean isUnequipping() { return state == State.UNEQUIP; }
    /** True while the off hand is part of the animation (hide the vanilla off-hand item). */
    public boolean leftHandBusy() { return state == State.PRESS || state == State.HOLD || state == State.RELEASE; }

    public void setUnequipCallback(Runnable r) { unequipDone = r; }

    private void play(String name, State s) {
        if (clips == null) reload();
        AnimationClip next = clips.get(name);
        if (next == null) return;
        blendFrom.clear();
        for (var e : current.entrySet()) blendFrom.put(e.getKey(), new BonePose().set(e.getValue()));
        blendT = state == State.HIDDEN ? 1f : 0f;
        clip = next;
        time = prevTime = 0;
        state = s;
    }

    private static void sound(SoundEvent e, float pitch, float vol) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(e, pitch, vol));
    }

    // ------------------------------------------------------------------ input

    public void onUse(InteractionHand hand) {
        if (state == State.IDLE || state == State.EQUIP && time > 0.6f || state == State.INSPECT) {
            menuOpened = false;
            pressDecided = false;
            pressFires = false;
            fired = false;
            chargeType = com.cataclysm.disasters.client.state.RemoteTargeting.loaded().disaster();
            play("press", State.PRESS);
        }
    }

    /** 0..1 while the button is being held towards a shot (the off hand travelling to the button). */
    public float chargeProgress() {
        if (state != State.PRESS || !useDown || clip == null) return fired ? 1 : 0;
        if (pressDecided) return pressFires ? 1 : 0;
        return Mth.clamp(time / CLICK_TIME, 0, 1);
    }

    public boolean isCharging() { return state == State.PRESS && useDown && (!pressDecided || pressFires); }
    public int chargeType() { return chargeType; }

    private static final float CLICK_TIME = 0.43f;

    public void onInspect() {
        if (state == State.IDLE) play("inspect", State.INSPECT);
    }

    /** Called when the interface closes. */
    public void onMenuClosed(boolean activated) {
        if (state == State.HOLD || state == State.PRESS) {
            play("release", State.RELEASE);
            queued = activated ? State.ACTIVATE : null;
        }
    }

    // ------------------------------------------------------------------ ticking

    public void clientTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) { state = State.HIDDEN; return; }
        ItemStack main = mc.player.getMainHandItem();
        boolean holding = main.is(ModItems.DISASTER_REMOTE);
        if (holding && (state == State.HIDDEN || state == State.UNEQUIP)) {
            play("equip", State.EQUIP);
            screenPower = 0;
        } else if (!holding && state != State.HIDDEN && state != State.UNEQUIP) {
            if (mc.screen instanceof DisasterControlScreen) mc.setScreen(null);
            play("unequip", State.UNEQUIP);
        }
        boolean down = holding && mc.screen == null && mc.options.keyUse.isDown();
        if (down && !useDown) onUse(InteractionHand.MAIN_HAND);
        useDown = down;
        // a fire was made: once the button is let go the hand withdraws and the device plays its activation
        if (state == State.HOLD && pressFires && !useDown) onMenuClosed(fired);
        ledPulse += 0.15f;
        if (screenFlash > 0) screenFlash = Math.max(0, screenFlash - 0.08f);
        if (state == State.IDLE || state == State.INSPECT || state == State.HOLD || state == State.ACTIVATE || state == State.RELEASE)
            screenPower = Math.min(1, screenPower + 0.08f);
        if (state == State.UNEQUIP || state == State.HIDDEN) screenPower = Math.max(0, screenPower - 0.2f);
    }

    /** Advances time (real frame delta) and returns the pose map to render. */
    public Map<String, BonePose> update(float yaw, float pitch) {
        if (clips == null) reload();
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0 : Mth.clamp((now - lastNanos) / 1e9f, 0, 0.1f);
        lastNanos = now;
        if (Minecraft.getInstance().isPaused()) dt = 0;
        if (clip != null && state != State.HIDDEN) {
            prevTime = time;
            time += dt;
            fireEvents(prevTime, time);
            if (time >= clip.length && !clip.loop) onClipEnd();
            // onClipEnd may finish the rig (UNEQUIP -> HIDDEN), which clears the clip
            if (clip == null) return current;
            clipPose.clear();
            clip.sample(Math.min(time, clip.length), clipPose);
        }
        blendT = Math.min(1f, blendT + dt / BLEND);
        float k = blendT * blendT * (3 - 2 * blendT);
        java.util.Set<String> names = new java.util.HashSet<>(clipPose.keySet());
        names.addAll(blendFrom.keySet());
        for (String n : names) {
            BonePose to = clipPose.getOrDefault(n, REST), from = blendFrom.getOrDefault(n, to);
            BonePose.lerp(from, to, k, current.computeIfAbsent(n, x -> new BonePose()));
        }
        updateSway(yaw, pitch, dt);
        return current;
    }

    private static final BonePose REST = new BonePose();

    private void fireEvents(float from, float to) {
        for (var e : clip.events.subMap(from, false, to, true).entrySet()) onEvent(e.getValue());
        if (from == 0 && clip.events.containsKey(0f)) onEvent(clip.events.get(0f));
    }

    private void onEvent(String ev) {
        Minecraft mc = Minecraft.getInstance();
        switch (ev) {
            case "pocket", "pull" -> sound(ModSounds.REMOTE_POCKET, ev.equals("pull") ? 1.25f : 1f, 0.6f);
            case "settle" -> { sound(ModSounds.REMOTE_BEEP, 1.6f, 0.25f); }
            case "click" -> {
                sound(ModSounds.REMOTE_CLICK, 1f, 0.9f);
                decidePress();
            }
            case "release" -> sound(ModSounds.REMOTE_RELEASE, 1f, 0.6f);
            case "screen_on" -> { screenPower = 1; screenFlash = 1; sound(ModSounds.REMOTE_BEEP, 1.2f, 0.5f); }
            case "open_menu" -> {
                if (!pressFires && !menuOpened && mc.player != null && mc.screen == null) {
                    menuOpened = true;
                    mc.setScreen(new com.cataclysm.disasters.client.gui.DisasterWheelScreen());
                }
            }
            case "activate" -> { screenFlash = 1; sound(ModSounds.REMOTE_ACTIVATE, 1f, 0.8f); }
            case "turn" -> sound(ModSounds.REMOTE_POCKET, 1.5f, 0.25f);
            default -> {}
        }
    }

    /** Called as the finger bottoms out the button: still held means fire at the crosshair, released means a tap. */
    private void decidePress() {
        if (pressDecided) return;
        pressDecided = true;
        if (!useDown) return; // a tap: the wheel opens
        pressFires = true;
        var t = com.cataclysm.disasters.client.state.RemoteTargeting.target;
        var sel = com.cataclysm.disasters.client.state.RemoteTargeting.loaded();
        if (t == null) {
            com.cataclysm.disasters.client.state.RemoteTargeting.noTargetAt = System.currentTimeMillis();
            sound(ModSounds.REMOTE_DENIED, 1f, 0.7f);
            return;
        }
        fired = true;
        screenFlash = 1;
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                new com.cataclysm.disasters.network.Payloads.Activate(sel.disaster(), sel.intensity(), true, t.x, t.y, t.z));
        com.cataclysm.disasters.client.state.RemoteTargeting.recordFired(com.cataclysm.disasters.disaster.DisasterType.byId(sel.disaster()).id);
    }

    private void onClipEnd() {
        switch (state) {
            case EQUIP, INSPECT, ACTIVATE -> play("idle", State.IDLE);
            case PRESS -> {
                state = State.HOLD;
                if (pressFires) return;
                if (!(Minecraft.getInstance().screen instanceof DisasterControlScreen) && menuOpened) onMenuClosed(false);
                else if (!menuOpened) { play("release", State.RELEASE); }
            }
            case HOLD -> {}
            case RELEASE -> {
                if (queued == State.ACTIVATE) play("activate", State.ACTIVATE);
                else play("idle", State.IDLE);
                queued = null;
            }
            case UNEQUIP -> { state = State.HIDDEN; clip = null; current.clear(); blendFrom.clear(); unequipDone.run(); }
            default -> {}
        }
    }

    private void updateSway(float yaw, float pitch, float dt) {
        if (dt <= 0) return;
        float dyaw = Mth.wrapDegrees(yaw - lastYaw), dpitch = pitch - lastPitch;
        lastYaw = yaw; lastPitch = pitch;
        // spring towards the opposite of the look velocity: the device lags behind the camera
        float targetX = Mth.clamp(-dyaw * 0.9f, -6, 6), targetY = Mth.clamp(dpitch * 0.9f, -6, 6);
        float stiffness = 90f, damping = 13f;
        swayVX += ((targetX - swayX) * stiffness - swayVX * damping) * dt;
        swayVY += ((targetY - swayY) * stiffness - swayVY * damping) * dt;
        swayX += swayVX * dt;
        swayY += swayVY * dt;
    }
}
