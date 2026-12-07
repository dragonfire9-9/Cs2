package com.cataclysm.disasters.autotest;

import com.cataclysm.disasters.client.gui.DisasterControlScreen;
import com.cataclysm.disasters.network.Payloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.util.ArrayList;
import java.util.List;

/**
 * Development-only scripted client session (never shipped in the release jar). Creates a world, exercises
 * the remote animations, the interface and every disaster, and captures screenshots for visual review.
 * Script steps are chosen with -Dnd.autotest.script=<name>.
 */
public class AutoTest implements ClientModInitializer {
    record Step(int delay, Runnable action) {}

    private final List<Step> steps = new ArrayList<>();
    private int index, timer;
    private boolean worldRequested;
    private int ingameTicks;

    private static Minecraft mc() { return Minecraft.getInstance(); }
    private static void cmd(String c) { mc().player.connection.sendCommand(c); }
    private static void shot(String name) {
        Screenshot.grab(mc().gameDirectory, "nd_" + name + ".png", mc().getMainRenderTarget(), m -> {});
        System.out.println("[AUTOTEST] screenshot " + name);
    }
    private void step(int wait, Runnable r) { steps.add(new Step(wait, r)); }

    /** Finds a dry-land column (or a coastline when {@code coast}) far enough from earlier test sites. */
    private static int[] findLand(int idx, boolean coast) {
        var level = mc().getSingleplayerServer().overworld();
        double angle = idx * 2.39996;
        for (int r = 350; r < 3000; r += 40) {
            for (int k = 0; k < 24; k++) {
                double a = angle + k * 0.26;
                int x = (int) (Math.cos(a) * (r + idx * 60)), z = (int) (Math.sin(a) * (r + idx * 60));
                var b = level.getUncachedNoiseBiome(x >> 2, 16, z >> 2);
                boolean water = b.is(net.minecraft.tags.BiomeTags.IS_OCEAN) || b.is(net.minecraft.tags.BiomeTags.IS_RIVER) || b.is(net.minecraft.tags.BiomeTags.IS_BEACH);
                boolean mountain = b.is(net.minecraft.tags.BiomeTags.IS_MOUNTAIN);
                if (coast) {
                    if (water || mountain) continue;
                    var near = level.getUncachedNoiseBiome((x + 64) >> 2, 16, z >> 2);
                    if (near.is(net.minecraft.tags.BiomeTags.IS_OCEAN)) return new int[]{x, z};
                } else if (!water && !mountain) return new int[]{x, z};
            }
        }
        return new int[]{0, 0};
    }

    /** Open grassland for long vistas. */
    private static int[] findOpen() {
        var level = mc().getSingleplayerServer().overworld();
        for (int r = 200; r < 4000; r += 48) for (int k = 0; k < 24; k++) {
            double a = k * 0.2618;
            int x = (int) (Math.cos(a) * r), z = (int) (Math.sin(a) * r);
            var b = level.getUncachedNoiseBiome(x >> 2, 16, z >> 2);
            if (b.is(net.minecraft.world.level.biome.Biomes.PLAINS) || b.is(net.minecraft.world.level.biome.Biomes.SAVANNA) || b.is(net.minecraft.world.level.biome.Biomes.SUNFLOWER_PLAINS) || b.is(net.minecraft.world.level.biome.Biomes.MEADOW))
                return new int[]{x, z};
        }
        return new int[]{0, 0};
    }

    /** Points the camera at the signature effect of the nearest disaster. */
    /** Start a disaster on the real surface a given distance ahead of the player. */
    private static void startAhead(String type, int level, double dist, double side) {
        var p = mc().player;
        double yaw = Math.toRadians(p.getYRot());
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double x = p.getX() + fx * dist - fz * side, z = p.getZ() + fz * dist + fx * side;
        var server = mc().getSingleplayerServer().overworld();
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        mc().getSingleplayerServer().execute(() -> {
            int y = server.getChunk(bx >> 4, bz >> 4).getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx & 15, bz & 15) + 1;
            mc().execute(() -> cmd(String.format(java.util.Locale.ROOT, "disaster start %s %d %.1f %d %.1f", type, level, x, y, z)));
        });
    }

    /** Frame the fused catastrophe from a vantage point dist blocks away and height blocks above its ground. */
    private static void view(double dist, double height) {
        for (var t : com.cataclysm.disasters.client.state.ClientDisasterState.DISASTERS.values()) {
            if (!t.cur.fused() || !t.cur.fusedLeader()) continue;
            double cx = t.cur.x(), cz = t.cur.z();
            int gy = (int) Math.max(t.cur.y(), t.type() == com.cataclysm.disasters.disaster.DisasterType.VOLCANO ? t.cur.e1() : t.cur.y());
            double vx = cx - dist * 0.8, vz = cz - dist * 0.6;
            int vy = gy + (int) height;
            cmd(String.format(java.util.Locale.ROOT, "tp @s %.1f %d %.1f facing %.1f %d %.1f", vx, vy, vz, cx, gy + 18, cz));
            return;
        }
    }

    private static void aim(String mode) {
        var p = mc().player;
        var t = com.cataclysm.disasters.client.state.ClientDisasterState.nearest(p.position());
        float yaw = p.getYRot(), pitch = -8;
        if (t != null) {
            double dx = t.cur.x() - p.getX(), dz = t.cur.z() - p.getZ();
            float toward = (float) Math.toDegrees(Math.atan2(-dx, dz));
            float wind = (float) Math.toDegrees(t.e(0, 1));
            switch (mode) {
                case "look" -> { yaw = toward; pitch = -6; }
                case "up" -> { yaw = toward; pitch = -30; }
                case "down" -> { yaw = toward; pitch = 25; }
                case "sky" -> { yaw = wind + 90; pitch = -40; }
                case "wind" -> { yaw = wind - 90; pitch = -10; }
                case "cross" -> { yaw = wind; pitch = 0; }
                default -> pitch = -4;
            }
            if (Math.abs(dx) + Math.abs(dz) < 2 && mode.equals("look")) pitch = 20;
        }
        p.setYRot(yaw); p.setXRot(pitch); p.yRotO = yaw; p.xRotO = pitch;
    }

    @Override
    public void onInitializeClient() {
        String script = System.getProperty("nd.autotest.script", "full");
        buildScript(script);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) { mc.setScreen(new TitleScreen()); return; }
            if (mc.screen instanceof TitleScreen && !worldRequested) {
                worldRequested = true;
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                LevelSettings settings = new LevelSettings("nd_test_" + script, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(settings.levelName(), settings, new WorldOptions(Long.parseLong(System.getProperty("nd.autotest.seed", "1234567")), true, false),
                        WorldPresets::createNormalWorldDimensions, null);
                return;
            }
            if (mc.player == null || mc.level == null) return;
            ingameTicks++;
            if (ingameTicks < 60) return;
            if (index >= steps.size()) return;
            if (++timer >= steps.get(index).delay()) {
                timer = 0;
                try { steps.get(index).action().run(); }
                catch (Throwable t) { System.out.println("[AUTOTEST] step " + index + " failed: " + t); t.printStackTrace(); }
                index++;
            }
        });
    }

    private void buildScript(String script) {
        step(1, () -> { cmd("gamemode creative"); cmd("time set 6000"); cmd("weather clear"); cmd("effect give @s minecraft:resistance infinite 255 true"); cmd("effect give @s minecraft:regeneration infinite 255 true"); cmd("effect give @s minecraft:saturation infinite 255 true"); });
        step(40, () -> { cmd("clear"); cmd("give @s natural_disasters:disaster_remote"); mc().player.getInventory().selected = 1; });
        if (script.equals("full") || script.equals("remote")) {
            step(10, () -> mc().player.getInventory().selected = 0);
            step(6, () -> shot("equip_mid"));
            step(30, () -> shot("idle"));
            step(5, () -> mc().gameMode.useItem(mc().player, InteractionHand.MAIN_HAND));
            step(6, () -> shot("press_reach"));
            step(3, () -> shot("press_contact"));
            step(20, () -> shot("menu"));
            step(5, () -> { if (mc().screen instanceof DisasterControlScreen s) s.keyPressed(264, 0, 0); });
            step(5, () -> { if (mc().screen instanceof DisasterControlScreen s) s.keyPressed(52, 0, 0); });
            step(10, () -> { if (mc().screen instanceof DisasterControlScreen s) s.keyPressed(257, 0, 0); });
            step(10, () -> shot("confirm"));
            step(5, () -> { if (mc().screen instanceof DisasterControlScreen s) { s.keyPressed(256, 0, 0); s.onClose(); } });
            step(8, () -> shot("release"));
            step(40, () -> { mc().gameMode.useItem(mc().player, InteractionHand.MAIN_HAND); });
            step(25, () -> { if (mc().screen instanceof DisasterControlScreen s) { s.keyPressed(257, 0, 0); } });
            step(5, () -> { if (mc().screen instanceof DisasterControlScreen s) { s.keyPressed(257, 0, 0); } });
            step(12, () -> shot("activate_countdown"));
            step(30, () -> shot("countdown_screen"));
            step(70, () -> shot("after_activation"));
            step(20, () -> com.cataclysm.disasters.client.anim.RemoteAnimator.INSTANCE.onInspect());
            step(22, () -> shot("inspect_back"));
            step(60, () -> mc().player.getInventory().selected = 1);
            step(4, () -> shot("unequip"));
            step(40, () -> cmd("disaster stop"));
        }
        if (script.equals("cine")) {
            java.util.function.Consumer<String> fx = m -> com.cataclysm.disasters.config.DisasterConfig.get().cinematicPostFx = m;
            step(10, () -> { cmd("gamemode creative"); var ab = mc().player.getAbilities(); ab.flying = true; mc().player.onUpdateAbilities(); int[] c = findOpen(); cmd("spreadplayers " + c[0] + " " + c[1] + " 0 4 false @s"); cmd("time set 12300"); });
            step(120, () -> { cmd("tp @s ~ ~18 ~"); });
            step(60, () -> { mc().player.setYRot(90); mc().player.setXRot(-6); mc().player.yRotO = 90; mc().player.xRotO = -6; });
            step(4, () -> fx.accept("OFF"));
            step(4, () -> shot("c_sunset_off"));
            step(2, () -> fx.accept("FULL"));
            step(20, () -> shot("c_sunset_full"));
            step(2, () -> { cmd("time set 6000"); cmd("disaster start tornado 4 ^ ^-18 ^120"); });
            step(220, () -> aim("look"));
            step(2, () -> fx.accept("OFF"));
            step(3, () -> shot("c_tornado_off"));
            step(2, () -> fx.accept("FULL"));
            step(20, () -> shot("c_tornado_full"));
            step(2, () -> { cmd("disaster stop"); cmd("kill @e[type=!player]"); cmd("weather clear"); cmd("time set 15000"); cmd("disaster start volcano 3 ^ ^-18 ^90"); });
            step(700, () -> aim("look"));
            step(2, () -> fx.accept("OFF"));
            step(3, () -> shot("c_volcano_off"));
            step(2, () -> fx.accept("FULL"));
            step(20, () -> shot("c_volcano_full"));
            step(2, () -> { cmd("disaster stop"); cmd("time set 7000"); cmd("disaster start wildfire 4 ^ ^-18 ^40"); });
            step(300, () -> aim("look"));
            step(2, () -> fx.accept("OFF"));
            step(3, () -> shot("c_wildfire_off"));
            step(2, () -> fx.accept("FULL"));
            step(20, () -> shot("c_wildfire_full"));
            step(10, () -> cmd("disaster stop"));
        }
        if (script.equals("catastrophe")) {
            Runnable cd3 = () -> { com.cataclysm.disasters.client.state.ClientDisasterState.countdownType = 0; com.cataclysm.disasters.client.state.ClientDisasterState.countdownIntensity = 4; };
            step(10, () -> { cmd("gamemode creative"); var ab = mc().player.getAbilities(); ab.flying = true; mc().player.onUpdateAbilities(); int[] c = findOpen(); cmd("spreadplayers " + c[0] + " " + c[1] + " 0 4 false @s"); cmd("time set 6000"); cmd("weather clear"); });
            step(120, () -> cmd("tp @s ~ ~22 ~"));
            step(60, () -> { mc().player.setYRot(90); mc().player.setXRot(8); mc().player.yRotO = 90; mc().player.xRotO = 8; });
            // countdown presentation (client side)
            for (int sec = 3; sec >= 1; sec--) {
                final int s2 = sec;
                step(s2 == 3 ? 2 : 20, () -> { cd3.run(); com.cataclysm.disasters.client.state.ClientDisasterState.countdownSeconds = s2; com.cataclysm.disasters.client.state.ClientDisasterState.countdownSetAt = System.currentTimeMillis(); com.cataclysm.disasters.client.fx.CinematicHud.onCountdown(0, s2); });
                step(s2 == 1 ? 2 : 9, () -> shot("k_countdown" + s2));
            }
            step(18, () -> { com.cataclysm.disasters.client.state.ClientDisasterState.countdownSeconds = -1; com.cataclysm.disasters.client.fx.CinematicHud.onCountdown(0, 0); });
            step(5, () -> shot("k_launch"));
            // firenado
            step(40, () -> startAhead("volcano", 3, 80, 0));
            step(300, () -> startAhead("tornado", 3, 80, 25));
            step(70, () -> aim("look"));
            step(25, () -> shot("k_merge_banner"));
            step(200, () -> view(130, 30));
            step(30, () -> shot("k_firenado"));
            step(120, () -> view(85, 22));
            step(30, () -> shot("k_firenado2"));
            // glacial eruption (hot + ice -> steam)
            step(5, () -> { cmd("disaster stop"); cmd("kill @e[type=!player]"); });
            step(200, () -> startAhead("volcano", 3, 90, 0));
            step(80, () -> startAhead("blizzard", 3, 90, 0));
            step(600, () -> view(120, 30));
            step(40, () -> shot("k_glacial"));
            step(10, () -> cmd("disaster stop"));
        }
        if (script.equals("designator")) {
            step(10, () -> mc().player.getInventory().selected = 0);
            step(30, () -> { mc().player.setXRot(18); mc().player.xRotO = 18; });
            step(4, () -> shot("d_aim_marker"));
            // tap: opens the wheel
            step(2, () -> mc().options.keyUse.setDown(true));
            step(2, () -> mc().options.keyUse.setDown(false));
            step(20, () -> shot("d_wheel"));
            step(4, () -> { if (mc().screen instanceof com.cataclysm.disasters.client.gui.DisasterWheelScreen s) s.keyPressed(262, 0, 0); });
            step(4, () -> { if (mc().screen instanceof com.cataclysm.disasters.client.gui.DisasterWheelScreen s) s.keyPressed(262, 0, 0); });
            step(4, () -> { if (mc().screen instanceof com.cataclysm.disasters.client.gui.DisasterWheelScreen s) s.keyPressed(52, 0, 0); });
            step(6, () -> shot("d_wheel_geo"));
            step(2, () -> { if (mc().screen instanceof com.cataclysm.disasters.client.gui.DisasterWheelScreen s) s.keyPressed(257, 0, 0); });
            step(30, () -> { mc().player.setXRot(22); mc().player.xRotO = 22; });
            step(4, () -> shot("d_loaded_marker"));
            // hold: fires at the crosshair when the finger bottoms out
            step(2, () -> mc().options.keyUse.setDown(true));
            step(6, () -> shot("d_charging"));
            step(10, () -> shot("d_fired"));
            step(4, () -> mc().options.keyUse.setDown(false));
            step(30, () -> shot("d_countdown"));
            step(120, () -> { mc().player.setXRot(5); mc().player.xRotO = 5; });
            step(2, () -> shot("d_impact"));
            step(160, () -> shot("d_impact_late"));
            step(20, () -> cmd("disaster stop"));
        }
        if (script.equals("mesh")) {
            step(20, () -> { cmd("gamemode creative"); var ab = mc().player.getAbilities(); ab.flying = true; mc().player.onUpdateAbilities(); cmd("tp @s ~ ~25 ~"); });
            step(20, () -> cmd("disaster start tornado 4 ^ ^-25 ^90"));
            step(160, () -> aim("look"));
            step(2, () -> shot("mesh_tornado"));
            step(5, () -> { mc().player.setYRot(180); mc().player.setXRot(0); mc().player.yRotO = 180; mc().player.xRotO = 0; });
            step(3, () -> shot("mesh_debug_north"));
            step(20, () -> { mc().player.setXRot(-60); });
            step(2, () -> shot("mesh_up"));
        }
        if (script.equals("full") || script.equals("disasters")) {
            // type, intensity, ticks before first shot, ticks before second shot, view mode
            // type, intensity, ticks before first shot, ticks before second shot, view mode, spawn distance ahead
            String[][] list = {
                    {"tornado", "4", "160", "200", "look", "120"}, {"supercell", "4", "200", "120", "up", "60"}, {"hurricane", "4", "300", "100", "up", "0"},
                    {"flash_flood", "4", "400", "300", "down", "20"}, {"earthquake", "4", "200", "160", "down", "12"}, {"volcano", "3", "600", "400", "look", "70"},
                    {"wildfire", "4", "300", "200", "look", "35"}, {"blizzard", "4", "260", "120", "flat", "0"}, {"sandstorm", "4", "200", "240", "wind", "0"},
                    {"meteor_shower", "5", "160", "120", "sky", "0"}, {"windstorm", "5", "200", "100", "cross", "0"}, {"landslide", "4", "100", "100", "look", "25"},
                    {"drought", "4", "300", "200", "flat", "0"}, {"hailstorm", "4", "200", "120", "flat", "0"}, {"tsunami", "4", "260", "160", "look", "0"}};
            int[] slot = {0};
            for (String[] d : list) {
                final int idx = slot[0]++;
                final boolean coast = d[0].equals("tsunami") || d[0].equals("hurricane");
                step(20, () -> { cmd("disaster stop"); cmd("kill @e[type=!player]"); cmd("time set 6000"); cmd("weather clear"); int[] c = findLand(idx, coast); cmd("spreadplayers " + c[0] + " " + c[1] + " 0 8 false @s"); mc().player.getInventory().selected = 1; });
                step(100, () -> { int[] c = findLand(idx, coast); cmd("spreadplayers " + c[0] + " " + c[1] + " 0 8 false @s"); });
                step(40, () -> { cmd("gamemode creative"); var ab = mc().player.getAbilities(); ab.flying = true; mc().player.onUpdateAbilities(); cmd("tp @s ~ ~4 ~"); });
                step(20, () -> cmd("disaster start " + d[0] + " " + d[1] + " ^ ^-4 ^" + d[5]));
                step(Integer.parseInt(d[2]), () -> { aim(d[4]); });
                step(2, () -> shot(d[0] + "_a"));
                step(Integer.parseInt(d[3]), () -> aim(d[4]));
                step(2, () -> shot(d[0] + "_b"));
            }
            step(40, () -> cmd("disaster stop"));
        }
        step(80, () -> { System.out.println("[AUTOTEST] done"); mc().stop(); });
    }
}
