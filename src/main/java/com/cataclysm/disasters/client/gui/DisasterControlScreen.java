package com.cataclysm.disasters.client.gui;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.client.anim.RemoteAnimator;
import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.disaster.Conditions;
import com.cataclysm.disasters.disaster.DisasterType;
import com.cataclysm.disasters.item.RemoteState;
import com.cataclysm.disasters.network.Payloads;
import com.cataclysm.disasters.registry.ModComponents;
import com.cataclysm.disasters.registry.ModItems;
import com.cataclysm.disasters.registry.ModSounds;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * Emergency management interface opened by pressing the remote's red button. Everything is laid out on a
 * 480x270 virtual canvas scaled to the window so the design holds at any GUI scale.
 */
public class DisasterControlScreen extends Screen {
    private static final ResourceLocation ICONS = NaturalDisasters.id("textures/gui/disaster_icons.png");
    private static final ResourceLocation SCAN = NaturalDisasters.id("textures/gui/scanlines.png");
    private static final int VW = 480, VH = 270;
    private static final int ACCENT = 0xFF5CF2B0, ACCENT_DIM = 0xFF2C8A66, PANEL = 0xE00A1412, PANEL2 = 0xF0101C1A, RED = 0xFFE8382E;

    private int selected;
    private int intensity;
    private float scroll, scrollTarget;
    private boolean confirming;
    private boolean activated;
    private float openAnim;
    private long openedAt;
    private int hoverId = -1;
    private final List<Btn> buttons = new ArrayList<>();
    private float scale; private int ox, oy;

    private record Btn(int id, int x, int y, int w, int h, String label, int color, boolean enabled) {
        boolean in(double mx, double my) { return mx >= x && my >= y && mx < x + w && my < y + h; }
    }

    public DisasterControlScreen() {
        super(Component.literal("Disaster Control"));
        var p = Minecraft.getInstance().player;
        RemoteState s = p != null ? p.getMainHandItem().getOrDefault(ModComponents.REMOTE_STATE, RemoteState.DEFAULT) : RemoteState.DEFAULT;
        selected = Mth.clamp(s.disaster(), 0, DisasterType.values().length - 1);
        intensity = Mth.clamp(s.intensity(), 1, 5);
        openedAt = System.currentTimeMillis();
    }

    @Override public boolean isPauseScreen() { return false; }

    private float time() { return (System.currentTimeMillis() - openedAt) / 1000f; }

    private void layout() {
        scale = Math.min(width / (float) VW, height / (float) VH);
        ox = (int) ((width - VW * scale) / 2 / scale);
        oy = (int) ((height - VH * scale) / 2 / scale);
    }

    private double vx(double mx) { return mx / scale - ox; }
    private double vy(double my) { return my / scale - oy; }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float pt) {
        g.fillGradient(0, 0, width, height, 0x90000000, 0xC0000A08);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        renderBackground(g, mouseX, mouseY, pt);
        layout();
        openAnim = Math.min(1, openAnim + 0.08f);
        scroll += (scrollTarget - scroll) * 0.3f;
        double mx = vx(mouseX), my = vy(mouseY);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        g.pose().pushPose();
        g.pose().scale(scale, scale, 1);
        g.pose().translate(ox, oy, 0);
        float ease = 1 - (float) Math.pow(1 - openAnim, 3);
        // CRT-style power-on: the panel unfolds vertically
        int half = (int) (VH / 2f * ease);
        g.enableScissor((int) (ox * scale), (int) ((oy + VH / 2f - half) * scale), (int) ((ox + VW) * scale), (int) ((oy + VH / 2f + half) * scale) + 1);
        buttons.clear();
        drawFrame(g);
        drawHeader(g);
        drawList(g, mx, my);
        drawDetails(g, mx, my);
        drawConditions(g);
        if (confirming) drawConfirm(g);
        for (Btn b : buttons) drawButton(g, b, b.in(mx, my));
        // subtle CRT scanlines (fill() blends; plain texture blits are not blended)
        for (int sy = 0; sy < VH; sy += 3) g.fill(0, sy, VW, sy + 1, 0x0C000000);
        g.disableScissor();
        g.pose().popPose();
        int newHover = -1;
        for (Btn b : buttons) if (b.in(mx, my) && b.enabled) newHover = b.id;
        if (newHover != hoverId && newHover != -1) sound(ModSounds.REMOTE_HOVER, 1.4f, 0.25f);
        hoverId = newHover;
    }

    private void drawFrame(GuiGraphics g) {
        g.fill(0, 0, VW, VH, PANEL);
        g.renderOutline(0, 0, VW, VH, ACCENT_DIM);
        int c = ACCENT, L = 14;
        for (int[] p : new int[][]{{0, 0, 1, 1}, {VW, 0, -1, 1}, {0, VH, 1, -1}, {VW, VH, -1, -1}}) {
            int x = p[0], y = p[1], sx = p[2], sy = p[3];
            g.fill(Math.min(x, x + sx * L), y - (sy < 0 ? 2 : 0), Math.max(x, x + sx * L), y + (sy > 0 ? 2 : 0), c);
            g.fill(x - (sx < 0 ? 2 : 0), Math.min(y, y + sy * L), x + (sx > 0 ? 2 : 0), Math.max(y, y + sy * L), c);
        }
    }

    private void drawHeader(GuiGraphics g) {
        g.fill(4, 4, VW - 4, 24, PANEL2);
        g.fill(4, 24, VW - 4, 25, ACCENT_DIM);
        g.drawString(font, "◆ EMERGENCY DISASTER CONTROL UNIT  EDCU-7", 10, 10, ACCENT, false);
        int level = ClientDisasterState.alertLevel();
        String[] names = {"STATUS: NORMAL", "STATUS: WATCH", "STATUS: WARNING", "STATUS: EMERGENCY"};
        int[] cols = {0xFF3AE07A, 0xFFE8C93A, 0xFFF08A24, RED};
        boolean blink = (System.currentTimeMillis() / 350) % 2 == 0;
        String st = names[level];
        if (level < 3 || blink) g.drawString(font, st, VW - 10 - font.width(st), 10, cols[level], false);
        var mc = Minecraft.getInstance();
        if (mc.level != null) {
            long tod = (mc.level.getDayTime() + 6000) % 24000;
            String clock = String.format("%02d:%02d", tod / 1000, (tod % 1000) * 60 / 1000);
            g.drawString(font, clock, VW - 20 - font.width(st) - font.width(clock), 10, ACCENT_DIM, false);
        }
    }

    private void drawList(GuiGraphics g, double mx, double my) {
        int x = 8, y = 30, w = 150, h = 176;
        g.fill(x, y, x + w, y + h, PANEL2);
        g.renderOutline(x, y, w, h, ACCENT_DIM);
        g.drawString(font, "THREAT CATALOGUE", x + 4, y + 4, ACCENT_DIM, false);
        int rowH = 20, top = y + 14;
        int maxScroll = Math.max(0, DisasterType.values().length * rowH - (h - 16));
        scrollTarget = Mth.clamp(scrollTarget, 0, maxScroll);
        scroll = Mth.clamp(scroll, 0, maxScroll);
        g.enableScissor(sx(x), sy(top), sx(x + w), sy(y + h - 2));
        float[] risk = ClientDisasterState.conditions.risk();
        for (DisasterType t : DisasterType.values()) {
            int ry = top + t.ordinal() * rowH - (int) scroll;
            if (ry + rowH < top || ry > y + h) continue;
            boolean sel = t.ordinal() == selected;
            boolean hov = mx >= x && mx < x + w && my >= ry && my < ry + rowH && my >= top && my < y + h;
            if (sel) g.fill(x + 2, ry, x + w - 2, ry + rowH - 1, 0x6040E0A0);
            else if (hov) g.fill(x + 2, ry, x + w - 2, ry + rowH - 1, 0x30FFFFFF);
            if (sel) g.fill(x + 2, ry, x + 4, ry + rowH - 1, ACCENT);
            int idx = t.ordinal();
            g.blit(ICONS, x + 6, ry + 2, 16, 16, (idx % 4) * 32, (idx / 4) * 32, 32, 32, 128, 128);
            g.drawString(font, font.plainSubstrByWidth(t.displayName, w - 32), x + 26, ry + 2, sel ? 0xFFFFFFFF : 0xFFB8D8C8, false);
            float r = idx < risk.length ? risk[idx] : 0;
            int bw = 50;
            g.fill(x + 26, ry + 13, x + 26 + bw, ry + 15, 0x40FFFFFF);
            g.fill(x + 26, ry + 13, x + 26 + (int) (bw * r), ry + 15, riskColor(r));
            for (int i = 0; i < t.baseThreat; i++) g.fill(x + 82 + i * 5, ry + 12, x + 85 + i * 5, ry + 16, 0xFFE06040);
            if (hov) buttonsHover(t.ordinal());
        }
        g.disableScissor();
        // scrollbar
        if (maxScroll > 0) {
            int bh = (int) ((h - 16) * (h - 16f) / (DisasterType.values().length * rowH));
            int by = top + (int) ((h - 16 - bh) * (scroll / maxScroll));
            g.fill(x + w - 4, by, x + w - 2, by + bh, ACCENT_DIM);
        }
    }

    private void buttonsHover(int id) {}

    private int sx(int vx) { return (int) ((vx + ox) * scale); }
    private int sy(int vy) { return (int) ((vy + oy) * scale); }

    private static int riskColor(float r) {
        return r > 0.66f ? 0xFFE8382E : r > 0.33f ? 0xFFF0A030 : 0xFF3AE07A;
    }

    private void drawDetails(GuiGraphics g, double mx, double my) {
        DisasterType t = DisasterType.byId(selected);
        int x = 164, y = 30, w = VW - x - 8;
        g.fill(x, y, x + w, y + 176, PANEL2);
        g.renderOutline(x, y, w, 176, ACCENT_DIM);
        // animated preview
        int pw = 150, ph = 92;
        g.fill(x + 5, y + 5, x + 7 + pw, y + 7 + ph, ACCENT_DIM);
        g.enableScissor(sx(x + 6), sy(y + 6), sx(x + 6 + pw), sy(y + 6 + ph));
        DisasterPreview.draw(g, t, intensity, x + 6, y + 6, pw, ph, time());
        g.disableScissor();
        g.drawString(font, "LIVE SIM", x + 9, y + 9, 0xC0FFFFFF, false);
        // title & stats
        int tx = x + pw + 14;
        g.blit(ICONS, tx, y + 6, 24, 24, (selected % 4) * 32, (selected / 4) * 32, 32, 32, 128, 128);
        g.drawString(font, t.displayName.toUpperCase(), tx + 28, y + 8, 0xFFFFFFFF, false);
        g.drawString(font, t.category.name(), tx + 28, y + 19, ACCENT_DIM, false);
        int threat = Math.min(5, t.baseThreat + (intensity >= 4 ? 1 : 0));
        g.drawString(font, "THREAT", tx, y + 36, 0xFF9AB8A8, false);
        for (int i = 0; i < 5; i++) g.fill(tx + 46 + i * 12, y + 36, tx + 56 + i * 12, y + 44, i < threat ? 0xFFE8382E : 0x40FFFFFF);
        g.drawString(font, "DIFFICULTY", tx, y + 48, 0xFF9AB8A8, false);
        int diff = Math.min(5, t.difficulty + (intensity - 1) / 2);
        for (int i = 0; i < 5; i++) g.fill(tx + 62 + i * 9, y + 48, tx + 69 + i * 9, y + 56, i < diff ? 0xFFF0A030 : 0x40FFFFFF);
        float r = ClientDisasterState.conditions.risk()[selected];
        g.drawString(font, "LOCAL RISK " + Math.round(r * 100) + "%", tx, y + 60, riskColor(r), false);
        int active = 0;
        for (var d : ClientDisasterState.DISASTERS.values()) if (d.type() == t) active++;
        g.drawString(font, active > 0 ? active + " ACTIVE NEARBY" : "NONE ACTIVE", tx, y + 72, active > 0 ? RED : 0xFF7A9A8A, false);
        // description
        List<FormattedCharSequence> lines = font.split(FormattedText.of(t.description), w - 12);
        int dy = y + 102;
        for (int i = 0; i < Math.min(3, lines.size()); i++) g.drawString(font, lines.get(i), x + 6, dy + i * 10, 0xFFC8E0D4, false);
        // intensity selector
        int iy = y + 136;
        g.drawString(font, "INTENSITY", x + 6, iy + 4, 0xFF9AB8A8, false);
        for (int i = 1; i <= 5; i++) {
            int bx = x + 60 + (i - 1) * 24;
            int col = i == intensity ? lerpColor(0xFF3AE07A, 0xFFE8382E, (i - 1) / 4f) : 0xFF1E302A;
            buttons.add(new Btn(100 + i, bx, iy, 20, 16, Integer.toString(i), col, true));
        }
        g.drawString(font, "L" + intensity + " " + DisasterType.intensityName(intensity).toUpperCase(), x + 186, iy + 4, lerpColor(0xFF3AE07A, 0xFFE8382E, (intensity - 1) / 4f), false);
        g.drawString(font, font.plainSubstrByWidth(t.intensityNotes[intensity - 1], w - 12), x + 6, iy + 22, 0xFFE0C890, false);
        // actions
        int by = y + 182;
        boolean arming = ClientDisasterState.countdownSeconds >= 0;
        buttons.add(new Btn(1, x, by, 100, 20, arming ? "ARMING T-" + ClientDisasterState.countdownSeconds : "⚠ ACTIVATE", RED, !arming));
        buttons.add(new Btn(2, x + 104, by, 96, 20, "STAND DOWN AREA", 0xFF3A6A8A, true));
        buttons.add(new Btn(3, x + 204, by, 62, 20, "ALL CLEAR", 0xFF3A6A8A, true));
        buttons.add(new Btn(4, x + 270, by, w - 270, 20, "EXIT", 0xFF2A3A36, true));
        if (System.currentTimeMillis() - ClientDisasterState.lastResultAt < 4000)
            g.drawString(font, ClientDisasterState.lastResult, x, by + 24, ClientDisasterState.lastResultOk ? ACCENT : RED, false);
    }

    private void drawConditions(GuiGraphics g) {
        Conditions c = ClientDisasterState.conditions;
        int x = 8, y = 210, w = 150, h = 54;
        g.fill(x, y, x + w, y + h, PANEL2);
        g.renderOutline(x, y, w, h, ACCENT_DIM);
        g.drawString(font, "ENVIRONMENT", x + 4, y + 3, ACCENT_DIM, false);
        String[] rows = {
                String.format("%s, %s", c.weatherName(), c.seasonName()),
                String.format("%.1f°C  RH %.0f%%  %.0fhPa", c.temperatureC(), c.humidity(), c.pressure()),
                String.format("Wind %.1fm/s %s", c.windSpeed(), ClientDisasterState.compass(Math.cos(c.windDir()), Math.sin(c.windDir()))),
                String.format("Soil %.0f%% Dry %.0f%% CAPE %.0f%%", c.rainfall() * 100, c.dryness() * 100, c.instability() * 100),
        };
        for (int i = 0; i < rows.length; i++) g.drawString(font, font.plainSubstrByWidth(rows[i], w - 8), x + 4, y + 13 + i * 10, 0xFFB8D8C8, false);
    }

    private void drawConfirm(GuiGraphics g) {
        g.fill(0, 0, VW, VH, 0xC0000000);
        DisasterType t = DisasterType.byId(selected);
        int w = 280, h = 120, x = (VW - w) / 2, y = (VH - h) / 2;
        boolean blink = (System.currentTimeMillis() / 300) % 2 == 0;
        g.fill(x, y, x + w, y + h, 0xF0140808);
        g.renderOutline(x, y, w, h, blink ? RED : 0xFF801A14);
        for (int i = 0; i < w; i += 12) g.fill(x + i, y, x + i + 6, y + 4, 0xFFE0B020);
        g.drawCenteredString(font, "⚠ CONFIRM ACTIVATION ⚠", x + w / 2, y + 12, RED);
        g.drawCenteredString(font, t.displayName.toUpperCase() + "  •  LEVEL " + intensity + " " + DisasterType.intensityName(intensity).toUpperCase(), x + w / 2, y + 30, 0xFFFFFFFF);
        g.drawCenteredString(font, font.plainSubstrByWidth(t.intensityNotes[intensity - 1], w - 16), x + w / 2, y + 44, 0xFFE0C890);
        g.drawCenteredString(font, "This will unleash a real disaster near your position.", x + w / 2, y + 60, 0xFFB0B0B0);
        buttons.clear();
        buttons.add(new Btn(10, x + 20, y + h - 32, 110, 20, "CONFIRM", RED, true));
        buttons.add(new Btn(11, x + w - 130, y + h - 32, 110, 20, "ABORT", 0xFF3A6A8A, true));
    }

    private void drawButton(GuiGraphics g, Btn b, boolean hover) {
        if (b.w == 0) return;
        int base = b.color;
        int fill = b.enabled ? (hover ? lerpColor(base, 0xFFFFFFFF, 0.25f) : lerpColor(base, 0xFF000000, 0.35f)) : 0xFF2A2A2A;
        g.fill(b.x, b.y, b.x + b.w, b.y + b.h, fill);
        g.renderOutline(b.x, b.y, b.w, b.h, b.enabled ? lerpColor(base, 0xFFFFFFFF, 0.4f) : 0xFF444444);
        g.drawCenteredString(font, b.label, b.x + b.w / 2, b.y + (b.h - 8) / 2, b.enabled ? 0xFFFFFFFF : 0xFF808080);
    }

    private static int lerpColor(int a, int b, float t) {
        int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return 0xFF000000 | (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double mx = vx(mouseX), my = vy(mouseY);
        for (Btn b : new ArrayList<>(buttons)) {
            if (b.enabled && b.in(mx, my)) { press(b.id); return true; }
        }
        if (!confirming && mx >= 8 && mx < 158 && my >= 44 && my < 206) {
            int idx = (int) ((my - 44 + scroll) / 20);
            if (idx >= 0 && idx < DisasterType.values().length) {
                selected = idx;
                sound(ModSounds.REMOTE_BEEP, 1.8f, 0.3f);
                sendSelection();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double sx, double sy) {
        scrollTarget -= (float) sy * 20;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!confirming) {
            if (key == 265) { selected = Math.floorMod(selected - 1, DisasterType.values().length); sendSelection(); ensureVisible(); return true; }
            if (key == 264) { selected = (selected + 1) % DisasterType.values().length; sendSelection(); ensureVisible(); return true; }
            if (key >= 49 && key <= 53) { intensity = key - 48; sendSelection(); return true; }
            if (key == 257 || key == 335) { press(1); return true; }
        } else {
            if (key == 257 || key == 335) { press(10); return true; }
            if (key == 256) { press(11); return true; }
        }
        return super.keyPressed(key, scan, mods);
    }

    private void ensureVisible() {
        float y = selected * 20;
        if (y < scrollTarget) scrollTarget = y;
        if (y + 20 > scrollTarget + 160) scrollTarget = y + 20 - 160;
    }

    private void press(int id) {
        switch (id) {
            case 1 -> { confirming = true; sound(ModSounds.ALERT_SIREN, 2f, 0.15f); sound(ModSounds.REMOTE_BEEP, 0.8f, 0.6f); }
            case 2 -> { ClientPlayNetworking.send(new Payloads.Cancel(1)); sound(ModSounds.REMOTE_BEEP, 1.0f, 0.5f); }
            case 3 -> { ClientPlayNetworking.send(new Payloads.Cancel(2)); sound(ModSounds.REMOTE_BEEP, 1.0f, 0.5f); }
            case 4 -> onClose();
            case 10 -> {
                sendSelection();
                ClientPlayNetworking.send(new Payloads.Activate(selected, intensity));
                activated = true;
                onClose();
            }
            case 11 -> { confirming = false; sound(ModSounds.REMOTE_DENIED, 1f, 0.5f); }
            default -> {
                if (id > 100 && id <= 105) { intensity = id - 100; sound(ModSounds.REMOTE_BEEP, 1.2f + intensity * 0.15f, 0.35f); sendSelection(); }
            }
        }
    }

    private void sendSelection() {
        ClientPlayNetworking.send(new Payloads.Select(selected, intensity));
        var p = Minecraft.getInstance().player;
        if (p != null && p.getMainHandItem().is(ModItems.DISASTER_REMOTE)) p.getMainHandItem().set(ModComponents.REMOTE_STATE, new RemoteState(selected, intensity));
    }

    private static void sound(SoundEvent e, float pitch, float vol) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(e, pitch, vol));
    }

    @Override
    public void onClose() {
        super.onClose();
        RemoteAnimator.INSTANCE.onMenuClosed(activated);
    }

    @Override
    public void removed() {
        super.removed();
        if (!activated) RemoteAnimator.INSTANCE.onMenuClosed(false);
    }
}
