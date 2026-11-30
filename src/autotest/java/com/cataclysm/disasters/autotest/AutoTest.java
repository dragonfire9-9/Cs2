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
        step(1, () -> { cmd("gamemode survival"); cmd("time set 6000"); cmd("weather clear"); cmd("effect give @s minecraft:resistance infinite 255 true"); cmd("effect give @s minecraft:regeneration infinite 255 true"); cmd("effect give @s minecraft:saturation infinite 255 true"); });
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
        if (script.equals("full") || script.equals("disasters")) {
            String[][] list = {
                    {"tornado", "4", "300"}, {"supercell", "4", "200"}, {"hurricane", "4", "260"}, {"flash_flood", "4", "400"}, {"earthquake", "4", "200"},
                    {"volcano", "4", "1500"}, {"wildfire", "4", "300"}, {"blizzard", "4", "300"}, {"sandstorm", "4", "300"}, {"meteor_shower", "5", "300"},
                    {"windstorm", "5", "260"}, {"landslide", "4", "300"}, {"drought", "4", "300"}, {"hailstorm", "4", "200"}, {"tsunami", "4", "500"}};
            for (String[] d : list) {
                step(20, () -> { cmd("disaster stop"); cmd("kill @e[type=!player]"); cmd("time set 6000"); cmd("weather clear"); mc().player.getInventory().selected = 1; });
                step(60, () -> { mc().player.setXRot(-8); cmd("disaster start " + d[0] + " " + d[1]); });
                int total = Integer.parseInt(d[2]);
                step(total / 2, () -> shot(d[0] + "_a"));
                step(total / 2, () -> shot(d[0] + "_b"));
                if (d[0].equals("tornado")) step(1, () -> { mc().player.setXRot(10); });
            }
            step(40, () -> cmd("disaster stop"));
        }
        step(80, () -> { System.out.println("[AUTOTEST] done"); mc().stop(); });
    }
}
