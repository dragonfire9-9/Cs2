package com.cataclysm.disasters.client.gui;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.client.anim.RemoteAnimator;
import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.client.state.RemoteTargeting;
import com.cataclysm.disasters.disaster.DisasterSpecs;
import com.cataclysm.disasters.disaster.DisasterSpecs.Footprint;
import com.cataclysm.disasters.disaster.DisasterType;
import com.cataclysm.disasters.item.RemoteState;
import com.cataclysm.disasters.network.Payloads;
import com.cataclysm.disasters.registry.ModComponents;
import com.cataclysm.disasters.registry.ModItems;
import com.cataclysm.disasters.registry.ModSounds;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * The disaster wheel: one class of disasters at a time as blades round a hub. The hub maps the pointed (or
 * loaded) disaster's footprint from above and to scale, with YOU at the distance you are aiming; the plate below
 * gives its live preview and its facts. Clicking a blade loads it into the remote; holding the button then fires
 * it at the crosshair. Laid out on a 520 x 300 virtual canvas scaled to the window.
 */
public class DisasterWheelScreen extends Screen {
    private static final ResourceLocation ICONS = NaturalDisasters.id("textures/gui/disaster_icons.png");
    private static final int VW = 520, VH = 300;
    private static final float CX = 260, CY = 130, R_OUT = 112, R_BLADE = 66, R_HUB = 60;
    private static final int ACCENT = 0xFF5CF2B0, DIM = 0xFF2C8A66, PANEL = 0xE60B1513, TEXT = 0xFFD8F0E4, RED = 0xFFE8382E;
    private static final DisasterType.Category[] CLASSES = DisasterType.Category.values();

    private int cls;
    private int hovered = -1;
    private int intensity;
    private float open;
    private long openedAt = System.currentTimeMillis();
    private float scale; private int ox, oy;
    private final List<Btn> buttons = new ArrayList<>();

    private record Btn(int id, int x, int y, int w, int h, String label, int color) {
        boolean in(double mx, double my) { return mx >= x && my >= y && mx < x + w && my < y + h; }
    }

    public DisasterWheelScreen() {
        super(Component.literal("Disaster Wheel"));
        RemoteState s = RemoteTargeting.loaded();
        cls = DisasterType.byId(s.disaster()).category.ordinal();
        intensity = Mth.clamp(s.intensity(), 1, 5);
    }

    @Override public boolean isPauseScreen() { return false; }

    private List<DisasterType> members(int c) {
        List<DisasterType> l = new ArrayList<>();
        for (DisasterType t : DisasterType.values()) if (t.category.ordinal() == c) l.add(t);
        return l;
    }

    private DisasterType shown() {
        List<DisasterType> m = members(cls);
        if (hovered >= 0 && hovered < m.size()) return m.get(hovered);
        DisasterType loaded = DisasterType.byId(RemoteTargeting.loaded().disaster());
        return loaded.category.ordinal() == cls ? loaded : m.get(0);
    }

    private void layout() {
        scale = Math.min(width / (float) VW, height / (float) VH);
        ox = (int) ((width - VW * scale) / 2 / scale);
        oy = (int) ((height - VH * scale) / 2 / scale);
    }
    private double vx(double mx) { return mx / scale - ox; }
    private double vy(double my) { return my / scale - oy; }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fillGradient(0, 0, width, height, 0x70000000, 0xA0000806);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        renderBackground(g, mouseX, mouseY, pt);
        layout();
        open = Math.min(1, open + 0.1f);
        double mx = vx(mouseX), my = vy(mouseY);
        List<DisasterType> m = members(cls);
        int newHover = bladeAt(mx, my, m.size());
        if (newHover != hovered && newHover >= 0) sound(ModSounds.REMOTE_HOVER, 1.3f + newHover * 0.05f, 0.25f);
        hovered = newHover;
        buttons.clear();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.pose().pushPose();
        g.pose().scale(scale, scale, 1);
        g.pose().translate(ox, oy, 0);
        float ease = 1 - (float) Math.pow(1 - open, 3);
        g.pose().translate(CX, CY, 0);
        g.pose().scale(0.85f + 0.15f * ease, 0.85f + 0.15f * ease, 1);
        g.pose().translate(-CX, -CY, 0);
        drawWheel(g, m);
        drawHub(g, shown());
        g.pose().popPose();
        g.pose().pushPose();
        g.pose().scale(scale, scale, 1);
        g.pose().translate(ox, oy, 0);
        drawClassArrows(g);
        drawTopBar(g);
        drawPlate(g, shown());
        for (Btn b : buttons) drawButton(g, b, b.in(mx, my));
        g.pose().popPose();
    }

    // ------------------------------------------------------------------ geometry helpers

    private static void sector(GuiGraphics g, float cx, float cy, float r0, float r1, float a0, float a1, int c0, int c1) {
        Matrix4f m = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        int seg = Math.max(2, (int) (Math.abs(a1 - a0) / 0.06f));
        for (int i = 0; i < seg; i++) {
            float t0 = a0 + (a1 - a0) * i / seg, t1 = a0 + (a1 - a0) * (i + 1) / seg;
            float c0x = Mth.cos(t0), s0 = Mth.sin(t0), c1x = Mth.cos(t1), s1 = Mth.sin(t1);
            vc.addVertex(m, cx + c0x * r1, cy + s0 * r1, 0).setColor(c1);
            vc.addVertex(m, cx + c0x * r0, cy + s0 * r0, 0).setColor(c0);
            vc.addVertex(m, cx + c1x * r0, cy + s1 * r0, 0).setColor(c0);
            vc.addVertex(m, cx + c1x * r1, cy + s1 * r1, 0).setColor(c1);
        }
        g.flush();
    }

    private static void ring(GuiGraphics g, float cx, float cy, float r, float w, int c) { sector(g, cx, cy, r - w / 2, r + w / 2, 0, Mth.TWO_PI, c, c); }

    private static void dashedRing(GuiGraphics g, float cx, float cy, float r, float w, int c) {
        int n = Math.max(12, (int) (r * 0.6f));
        for (int i = 0; i < n; i += 2) sector(g, cx, cy, r - w / 2, r + w / 2, i * Mth.TWO_PI / n, (i + 1) * Mth.TWO_PI / n, c, c);
    }

    private static void line(GuiGraphics g, float x0, float y0, float x1, float y1, float w, int c) {
        Matrix4f m = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        float dx = x1 - x0, dy = y1 - y0, l = Mth.sqrt(dx * dx + dy * dy);
        if (l < 1e-3f) return;
        float nx = -dy / l * w / 2, ny = dx / l * w / 2;
        vc.addVertex(m, x0 + nx, y0 + ny, 0).setColor(c);
        vc.addVertex(m, x0 - nx, y0 - ny, 0).setColor(c);
        vc.addVertex(m, x1 - nx, y1 - ny, 0).setColor(c);
        vc.addVertex(m, x1 + nx, y1 + ny, 0).setColor(c);
        g.flush();
    }

    private static int argb(int a, int rgb) { return (Mth.clamp(a, 0, 255) << 24) | (rgb & 0xFFFFFF); }

    // ------------------------------------------------------------------ wheel

    private float bladeStart(int i, int n) { return -Mth.HALF_PI - Mth.PI / n + i * Mth.TWO_PI / n; }

    private int bladeAt(double mx, double my, int n) {
        double dx = mx - CX, dy = my - CY, r = Math.sqrt(dx * dx + dy * dy);
        if (r < R_BLADE - 2 || r > R_OUT + 2) return -1;
        double a = Math.atan2(dy, dx) + Mth.HALF_PI + Mth.PI / n;
        a = ((a % (Math.PI * 2)) + Math.PI * 2) % (Math.PI * 2);
        return Math.min(n - 1, (int) (a / (Math.PI * 2 / n)));
    }

    private void drawWheel(GuiGraphics g, List<DisasterType> m) {
        int n = m.size();
        float gap = n > 1 ? 0.035f : 0;
        ring(g, CX, CY, R_OUT + 6, 1, argb(70, ACCENT));
        for (int k = 0; k < 120; k++) {
            float a = k * Mth.TWO_PI / 120, len = k % 10 == 0 ? 4 : 2;
            line(g, CX + Mth.cos(a) * (R_OUT + 8), CY + Mth.sin(a) * (R_OUT + 8), CX + Mth.cos(a) * (R_OUT + 8 + len), CY + Mth.sin(a) * (R_OUT + 8 + len), 0.6f, argb(60, ACCENT));
        }
        RemoteState loaded = RemoteTargeting.loaded();
        for (int i = 0; i < n; i++) {
            DisasterType t = m.get(i);
            float a0 = bladeStart(i, n) + gap, a1 = bladeStart(i, n) + Mth.TWO_PI / n - gap;
            boolean hov = i == hovered, isLoaded = t.ordinal() == loaded.disaster();
            int base = hov ? 0xF0182C28 : 0xE8101A18;
            sector(g, CX, CY, R_BLADE, R_OUT, a0, a1, base, hov ? 0xF0223C36 : 0xE8141F1D);
            sector(g, CX, CY, R_OUT - 2, R_OUT, a0, a1, argb(hov ? 255 : 140, t.color), argb(hov ? 255 : 140, t.color));
            if (isLoaded) sector(g, CX, CY, R_BLADE, R_BLADE + 2.5f, a0, a1, 0xFFF0B030, 0xFFF0B030);
            float mid = (a0 + a1) / 2, rr = n == 1 ? (R_BLADE + R_OUT) / 2 : (R_BLADE + R_OUT) / 2 + 1;
            float bx = CX + Mth.cos(mid) * rr, by = CY + Mth.sin(mid) * rr;
            if (n == 1) { bx = CX; by = CY - (R_BLADE + R_OUT) / 2; }
            int idx = t.ordinal();
            RenderSystem.enableBlend();
            g.blit(ICONS, (int) bx - 10, (int) by - 17, 20, 20, (idx % 4) * 32, (idx / 4) * 32, 32, 32, 128, 128);
            String name = DisasterSpecs.shortName(t);
            g.pose().pushPose();
            g.pose().translate(bx, by + 5, 0);
            g.pose().scale(0.75f, 0.75f, 1);
            g.drawCenteredString(font, name, 0, 0, hov ? 0xFFFFFFFF : TEXT);
            int fired = RemoteTargeting.firedCount(t.id);
            String tag = isLoaded ? "LOADED" : fired == 0 ? "UNFIRED" : "FIRED " + fired + "x";
            g.drawCenteredString(font, tag, 0, 11, isLoaded ? 0xFFF0B030 : fired == 0 ? argb(255, t.color) : 0xFF7A9A8A);
            g.pose().popPose();
        }
        // class name tab
        String cn = CLASSES[cls].name();
        int w = font.width(cn) + 10;
        g.fill((int) CX - w / 2, (int) (CY - R_OUT - 13), (int) CX + w / 2, (int) (CY - R_OUT - 2), 0xF00B1513);
        g.renderOutline((int) CX - w / 2, (int) (CY - R_OUT - 13), w, 11, DIM);
        g.drawCenteredString(font, cn, (int) CX, (int) (CY - R_OUT - 11), TEXT);
    }

    private void drawHub(GuiGraphics g, DisasterType t) {
        sector(g, CX, CY, 0, R_HUB, 0, Mth.TWO_PI, 0xF5070D0C, 0xF50C1614);
        ring(g, CX, CY, R_HUB, 1.2f, argb(160, ACCENT));
        Footprint f = DisasterSpecs.footprint(t, intensity);
        float you = RemoteTargeting.target != null ? (float) RemoteTargeting.targetDistance : DisasterSpecs.standOff(t, intensity);
        float extent = Math.max(f.area(), you) * 1.12f;
        float scaleR = 40f / extent; // map radius 40 px
        float mcx = CX, mcy = CY - 8;
        int col = t.color;
        // distance rings
        int step = niceStep(extent / 2.5f);
        for (int d = step; d < extent; d += step) {
            ring(g, mcx, mcy, d * scaleR, 0.5f, argb(55, 0x9AD8C0));
            g.pose().pushPose();
            g.pose().translate(mcx + 1, mcy - d * scaleR - 5, 0);
            g.pose().scale(0.5f, 0.5f, 1);
            g.drawString(font, d + "", 0, 0, 0x909AD8C0, false);
            g.pose().popPose();
        }
        g.pose().pushPose();
        g.pose().translate(mcx, mcy - 46, 0);
        g.pose().scale(0.55f, 0.55f, 1);
        g.drawCenteredString(font, Math.round(extent) + " BLOCKS", 0, 0, 0xFF9AD8C0);
        g.pose().popPose();
        float time = (System.currentTimeMillis() - openedAt) / 1000f;
        // footprint drawn by shape
        dashedRing(g, mcx, mcy, f.area() * scaleR, 0.8f, argb(150, col));
        switch (f.shape()) {
            case VORTEX -> {
                sector(g, mcx, mcy, 0, f.damage() * scaleR, 0, Mth.TWO_PI, argb(60, col), argb(25, col));
                for (int arm = 0; arm < 4; arm++) for (int k = 0; k < 26; k++) {
                    float a = time * 0.6f + arm * Mth.HALF_PI + k * 0.16f, r = (f.core() + k * (f.damage() - f.core()) / 26f) * scaleR;
                    sector(g, mcx + Mth.cos(a) * r, mcy + Mth.sin(a) * r, 0, 0.9f, 0, Mth.TWO_PI, argb(200 - k * 6, col), argb(200 - k * 6, col));
                }
                ring(g, mcx, mcy, f.core() * scaleR, 1.2f, argb(255, col));
            }
            case TRACK -> {
                // the tornado forms ahead and heads for you
                float sy = mcy - (you) * scaleR;
                line(g, mcx, sy, mcx, mcy + you * scaleR * 0.2f, f.damage() * 2 * scaleR, argb(55, col));
                sector(g, mcx, sy, 0, Math.max(1.5f, f.core() * scaleR), 0, Mth.TWO_PI, argb(220, col), argb(220, col));
                ring(g, mcx, sy, f.area() * scaleR, 0.8f, argb(120, col));
            }
            case SWATH -> {
                float hw = f.damage() * scaleR;
                sector(g, mcx, mcy, 0, f.area() * scaleR, Mth.PI + 0.35f, Mth.TWO_PI - 0.35f, argb(30, col), argb(30, col));
                for (int k = 0; k < 6; k++) {
                    float yy = mcy - f.area() * scaleR + ((time * 12 + k * 14) % (f.area() * scaleR * 2));
                    line(g, mcx - hw, yy, mcx + hw, yy, 1.2f, argb(150, col));
                }
            }
            case CONE -> {
                sector(g, mcx, mcy, 0, f.damage() * scaleR, 0, Mth.TWO_PI, argb(110, 0x3C3030), argb(110, 0x3C3030));
                sector(g, mcx, mcy, 0, Math.max(1.2f, f.core() * scaleR), 0, Mth.TWO_PI, 0xFFFF6A1A, 0xFFFF6A1A);
                ring(g, mcx, mcy, f.damage() * scaleR, 1.2f, argb(255, col));
            }
            case FAULTS -> {
                ring(g, mcx, mcy, f.damage() * scaleR, 1.2f, argb(200, col));
                for (int k = 0; k < 3; k++) {
                    float a = 0.4f + k * 2.1f, l = f.core() * scaleR * (0.8f + k * 0.25f);
                    float x0 = mcx - Mth.cos(a) * l, y0 = mcy - Mth.sin(a) * l, x1 = mcx + Mth.cos(a + 0.2f) * l, y1 = mcy + Mth.sin(a + 0.2f) * l;
                    line(g, x0, y0, mcx, mcy, 1.4f, 0xFFFF7030);
                    line(g, mcx, mcy, x1, y1, 1.4f, 0xFFFF7030);
                }
            }
            case SLOPE -> {
                float len = f.core() * scaleR, hw = f.damage() * scaleR;
                for (int k = 0; k < 10; k++) line(g, mcx - hw * (1 - k / 12f), mcy - len / 2 + k * len / 10, mcx + hw * (1 - k / 12f), mcy - len / 2 + k * len / 10 + 1, len / 11, argb(70 + k * 12, col));
            }
            case SPREAD -> {
                float grow = (time * 0.25f) % 1f;
                sector(g, mcx, mcy, 0, f.damage() * scaleR * (0.2f + 0.8f * grow), 0, Mth.TWO_PI, argb(90, col), argb(20, col));
                ring(g, mcx, mcy, f.damage() * scaleR, 1, argb(200, col));
            }
            case IMPACTS -> {
                ring(g, mcx, mcy, f.damage() * scaleR, 1, argb(200, col));
                for (int k = 0; k < 14; k++) {
                    float a = k * 2.399f, r = Mth.sqrt((k + 0.5f) / 14f) * f.damage() * scaleR * 0.95f;
                    float pulse = ((time * 1.5f + k * 0.37f) % 1f);
                    sector(g, mcx + Mth.cos(a) * r, mcy + Mth.sin(a) * r, 0, Math.max(0.8f, f.core() * scaleR) * (0.6f + pulse), 0, Mth.TWO_PI, argb((int) (230 * (1 - pulse)), col), argb((int) (230 * (1 - pulse)), col));
                }
            }
            default -> {
                sector(g, mcx, mcy, 0, f.damage() * scaleR, 0, Mth.TWO_PI, argb(70, col), argb(30, col));
                ring(g, mcx, mcy, f.damage() * scaleR, 1.2f, argb(230, col));
            }
        }
        // target cross and YOU
        line(g, mcx - 3, mcy, mcx + 3, mcy, 0.7f, 0xFFFFFFFF);
        line(g, mcx, mcy - 3, mcx, mcy + 3, 0.7f, 0xFFFFFFFF);
        float yy = mcy + Math.min(you * scaleR, 42);
        line(g, mcx, mcy, mcx, yy, 0.5f, 0x60FFFFFF);
        sector(g, mcx, yy, 0, 1.6f, 0, Mth.TWO_PI, 0xFFFFFFFF, 0xFFFFFFFF);
        g.pose().pushPose();
        g.pose().translate(mcx + 3, yy - 2, 0);
        g.pose().scale(0.5f, 0.5f, 1);
        g.drawString(font, RemoteTargeting.target != null ? "YOU " + Math.round(you) + "m" : "YOU", 0, 0, 0xFFFFFFFF, false);
        g.pose().popPose();
        // intensity row (this disaster's own setting)
        line(g, CX - 40, CY + 33, CX + 40, CY + 33, 0.5f, argb(90, ACCENT));
        g.pose().pushPose();
        g.pose().translate(CX, CY + 36, 0);
        g.pose().scale(0.55f, 0.55f, 1);
        g.drawCenteredString(font, "INTENSITY", 0, 0, 0xFF9AB8A8);
        g.pose().popPose();
        for (int i = 1; i <= 5; i++) {
            int bx = (int) CX - 31 + (i - 1) * 13;
            int c = i == intensity ? lerp(0xFF3AE07A, RED, (i - 1) / 4f) : 0xFF1B2A26;
            buttons.add(new Btn(100 + i, bx, (int) CY + 42, 11, 10, Integer.toString(i), c));
        }
    }

    private static int niceStep(float v) {
        int[] steps = {5, 10, 20, 25, 50, 100, 200, 250, 500};
        for (int s : steps) if (s >= v) return s;
        return 1000;
    }

    private void drawClassArrows(GuiGraphics g) {
        int prev = Math.floorMod(cls - 1, CLASSES.length), next = (cls + 1) % CLASSES.length;
        arrowBox(g, 200, (int) CX - 186, prev, "‹");
        arrowBox(g, 201, (int) CX + 136, next, "›");
    }

    private void arrowBox(GuiGraphics g, int id, int x, int c, String glyph) {
        int y = (int) CY - 22;
        buttons.add(new Btn(id, x, y, 50, 44, "", 0xFF101A18));
        g.fill(x, y, x + 50, y + 44, 0xE00B1513);
        g.renderOutline(x, y, 50, 44, DIM);
        g.drawCenteredString(font, glyph, x + 25, y + 6, TEXT);
        g.pose().pushPose();
        g.pose().translate(x + 25, y + 20, 0);
        g.pose().scale(0.65f, 0.65f, 1);
        g.drawCenteredString(font, CLASSES[c].name(), 0, 0, TEXT);
        int unfired = 0;
        for (DisasterType t : members(c)) if (RemoteTargeting.firedCount(t.id) == 0) unfired++;
        g.drawCenteredString(font, unfired > 0 ? unfired + " UNFIRED" : members(c).size() + " TYPES", 0, 12, 0xFF7A9A8A);
        g.pose().popPose();
    }

    private void drawTopBar(GuiGraphics g) {
        boolean td = ClientDisasterState.terrainDamage;
        buttons.add(new Btn(300, 8, 6, 124, 16, "TERRAIN DAMAGE " + (td ? "ON" : "OFF"), td ? 0xFF2E6A4A : 0xFF6A2E2A));
        if (!ClientDisasterState.DISASTERS.isEmpty()) buttons.add(new Btn(301, 136, 6, 84, 16, "STAND DOWN", RED));
        buttons.add(new Btn(302, VW - 76, 6, 68, 16, "DETAILS", 0xFF2A3A36));
        int level = ClientDisasterState.alertLevel();
        String[] names = {"NORMAL", "WATCH", "WARNING", "EMERGENCY"};
        int[] cols = {0xFF3AE07A, 0xFFE8C93A, 0xFFF08A24, RED};
        g.drawString(font, "EDCU-7 • " + names[level], VW - 82 - font.width("EDCU-7 • " + names[level]) - 6, 10, cols[level], false);
        if (System.currentTimeMillis() - ClientDisasterState.lastResultAt < 3500)
            g.drawString(font, ClientDisasterState.lastResult, 8, 26, ClientDisasterState.lastResultOk ? ACCENT : RED, false);
    }

    private void drawPlate(GuiGraphics g, DisasterType t) {
        int x = 108, y = 250, w = VW - 216, h = 46;
        g.fill(x, y, x + w, y + h, PANEL);
        g.renderOutline(x, y, w, h, DIM);
        g.fill(x, y, x + 2, y + h, argb(255, t.color));
        int pw = 74, ph = 38;
        g.enableScissor(sx(x + 4), sy(y + 4), sx(x + 4 + pw), sy(y + 4 + ph));
        DisasterPreview.draw(g, t, intensity, x + 4, y + 4, pw, ph, (System.currentTimeMillis() - openedAt) / 1000f);
        g.disableScissor();
        Footprint f = DisasterSpecs.footprint(t, intensity);
        int tx = x + pw + 10;
        g.drawString(font, t.displayName.toUpperCase(), tx, y + 4, 0xFFFFFFFF, false);
        g.drawString(font, "L" + intensity + " " + DisasterType.intensityName(intensity).toUpperCase(), tx + font.width(t.displayName.toUpperCase()) + 6, y + 4, lerp(0xFF3AE07A, RED, (intensity - 1) / 4f), false);
        // what it does to you: right-aligned, never over the name
        int nameEnd = tx + font.width(t.displayName.toUpperCase()) + 6 + font.width("L" + intensity + " " + DisasterType.intensityName(intensity).toUpperCase()) + 8;
        int room = (int) ((x + w - 4 - nameEnd) / 0.6f);
        String eff = font.plainSubstrByWidth(DisasterSpecs.effectOnYou(t), Math.max(0, room));
        g.pose().pushPose();
        g.pose().translate(x + w - 4, y + 5, 0);
        g.pose().scale(0.6f, 0.6f, 1);
        g.drawString(font, eff, -font.width(eff), 0, 0xFFE0C890, false);
        g.pose().popPose();
        String[][] facts = {
                {"AREA", Math.round(f.area()) + " block radius"},
                {"RUNS", DisasterSpecs.duration(f.seconds())},
                {"RANGE", ClientDisasterState.range + " blocks"},
                {"FIRED", RemoteTargeting.firedCount(t.id) == 0 ? "never" : RemoteTargeting.firedCount(t.id) + "x"}};
        for (int i = 0; i < facts.length; i++) {
            int fx = tx + (i % 2) * 72, fy = y + 15 + (i / 2) * 15;
            g.pose().pushPose();
            g.pose().translate(fx, fy, 0);
            g.pose().scale(0.55f, 0.55f, 1);
            g.drawString(font, facts[i][0], 0, 0, 0xFF7A9A8A, false);
            g.pose().popPose();
            g.pose().pushPose();
            g.pose().translate(fx, fy + 5, 0);
            g.pose().scale(0.75f, 0.75f, 1);
            g.drawString(font, facts[i][1], 0, 0, TEXT, false);
            g.pose().popPose();
        }
        String note = t.intensityNotes[intensity - 1];
        g.pose().pushPose();
        int noteX = tx + 146, noteW = (int) ((x + w - 6 - noteX) / 0.6f);
        g.pose().translate(noteX, y + 16, 0);
        g.pose().scale(0.6f, 0.6f, 1);
        int ly = 0;
        for (var line : font.split(net.minecraft.network.chat.FormattedText.of(note), noteW)) { if (ly > 40) break; g.drawString(font, line, 0, ly, 0xFFC8B890, false); ly += 10; }
        g.pose().popPose();
        String hint = "CLICK A BLADE TO LOAD • HOLD THE BUTTON TO FIRE AT THE CROSSHAIR";
        g.pose().pushPose();
        g.pose().translate(VW / 2f, y - 8, 0);
        g.pose().scale(0.55f, 0.55f, 1);
        g.drawCenteredString(font, hint, 0, 0, 0xFF7A9A8A);
        g.pose().popPose();
    }

    private int sx(int vx) { return (int) ((vx + ox) * scale); }
    private int sy(int vy) { return (int) ((vy + oy) * scale); }

    private void drawButton(GuiGraphics g, Btn b, boolean hover) {
        int fill = hover ? lerp(b.color, 0xFFFFFFFF, 0.25f) : lerp(b.color, 0xFF000000, 0.3f);
        g.fill(b.x, b.y, b.x + b.w, b.y + b.h, b.id >= 200 && b.id < 300 ? 0 : fill);
        if (b.label.isEmpty()) return;
        g.renderOutline(b.x, b.y, b.w, b.h, lerp(b.color, 0xFFFFFFFF, 0.4f));
        if (b.h <= 10) {
            g.pose().pushPose();
            g.pose().translate(b.x + b.w / 2f, b.y + 2, 0);
            g.pose().scale(0.7f, 0.7f, 1);
            g.drawCenteredString(font, b.label, 0, 0, 0xFFFFFFFF);
            g.pose().popPose();
        } else g.drawCenteredString(font, b.label, b.x + b.w / 2, b.y + (b.h - 8) / 2, 0xFFFFFFFF);
    }

    private static int lerp(int a, int b, float t) {
        int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return 0xFF000000 | (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double mx = vx(mouseX), my = vy(mouseY);
        if (button == 1) { turn(1); return true; }
        for (Btn b : new ArrayList<>(buttons)) if (b.in(mx, my)) { press(b.id); return true; }
        List<DisasterType> m = members(cls);
        int blade = bladeAt(mx, my, m.size());
        if (blade >= 0) { load(m.get(blade), true); return true; }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) { turn(sy > 0 ? -1 : 1); return true; }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 263) { turn(-1); return true; }
        if (key == 262) { turn(1); return true; }
        if (key >= 49 && key <= 53) { intensity = key - 48; load(shown(), false); return true; }
        if ((key == 257 || key == 335)) { load(shown(), true); return true; }
        if (com.cataclysm.disasters.client.NaturalDisastersClient.wheelKey != null && com.cataclysm.disasters.client.NaturalDisastersClient.wheelKey.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    private void turn(int d) {
        cls = Math.floorMod(cls + d, CLASSES.length);
        hovered = -1;
        sound(ModSounds.REMOTE_BEEP, 1.6f, 0.3f);
    }

    private void press(int id) {
        switch (id) {
            case 200 -> turn(-1);
            case 201 -> turn(1);
            case 300 -> { ClientPlayNetworking.send(new Payloads.ToggleTerrain(!ClientDisasterState.terrainDamage)); sound(ModSounds.REMOTE_BEEP, 1f, 0.5f); }
            case 301 -> { ClientPlayNetworking.send(new Payloads.Cancel(2)); sound(ModSounds.REMOTE_DENIED, 1f, 0.5f); }
            case 302 -> Minecraft.getInstance().setScreen(new DisasterControlScreen());
            default -> { if (id > 100 && id <= 105) { intensity = id - 100; load(shown(), false); } }
        }
    }

    /** Loads the disaster into the remote; closes the wheel unless only a setting changed. */
    private void load(DisasterType t, boolean close) {
        ClientPlayNetworking.send(new Payloads.Select(t.ordinal(), intensity));
        var p = Minecraft.getInstance().player;
        if (p != null && p.getMainHandItem().is(ModItems.DISASTER_REMOTE)) p.getMainHandItem().set(ModComponents.REMOTE_STATE, new RemoteState(t.ordinal(), intensity));
        sound(ModSounds.REMOTE_BEEP, close ? 1.9f : 1.2f + intensity * 0.12f, 0.5f);
        if (close) onClose();
    }

    private static void sound(SoundEvent e, float pitch, float vol) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(e, pitch, vol));
    }

    @Override
    public void onClose() {
        super.onClose();
        RemoteAnimator.INSTANCE.onMenuClosed(false);
    }

    @Override
    public void removed() {
        super.removed();
        RemoteAnimator.INSTANCE.onMenuClosed(false);
    }
}
