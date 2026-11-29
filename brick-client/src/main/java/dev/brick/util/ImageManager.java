package dev.brick.util;

import com.mojang.blaze3d.platform.NativeImage;
import dev.brick.BrickConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;

/** Imports a user image (png/jpg/bmp) into a texture. */
public final class ImageManager {
	private static final Identifier ID = Identifier.fromNamespaceAndPath("brickclient", "user_image");
	private static boolean loaded, pendingInitial = true;
	private static int w, h, avg = 0xFF202030;
	private static String status = "No image";

	private ImageManager() {}

	public static boolean has() { return loaded; }
	public static int average() { return avg; }
	public static String status() { return status; }

	public static void tick(Minecraft mc) {
		if (pendingInitial) {
			pendingInitial = false;
			if (!BrickConfig.imagePath.isEmpty()) load(BrickConfig.imagePath);
		}
	}

	public static void pick() {
		try (MemoryStack st = MemoryStack.stackPush()) {
			PointerBuffer f = st.mallocPointer(4);
			f.put(st.UTF8("*.png")).put(st.UTF8("*.jpg")).put(st.UTF8("*.jpeg")).put(st.UTF8("*.bmp")).flip();
			String r = TinyFileDialogs.tinyfd_openFileDialog("Pick an image", BrickConfig.imagePath, f, "Images", false);
			if (r != null) load(r);
		} catch (Throwable t) {
			status = "Dialog failed: " + t.getClass().getSimpleName();
		}
	}

	public static void load(String path) {
		try {
			BufferedImage img = ImageIO.read(new File(path));
			if (img == null) { status = "Unsupported image"; return; }
			if (img.getWidth() > 2048) {
				int nh = img.getHeight() * 2048 / img.getWidth();
				BufferedImage s = new BufferedImage(2048, nh, BufferedImage.TYPE_INT_ARGB);
				Graphics2D g2 = s.createGraphics();
				g2.drawImage(img.getScaledInstance(2048, nh, java.awt.Image.SCALE_SMOOTH), 0, 0, null);
				g2.dispose();
				img = s;
			}
			long r = 0, gg = 0, b = 0; int n = 0;
			for (int y = 0; y < img.getHeight(); y += Math.max(1, img.getHeight() / 24))
				for (int x = 0; x < img.getWidth(); x += Math.max(1, img.getWidth() / 24)) {
					int p = img.getRGB(x, y); r += (p >> 16) & 255; gg += (p >> 8) & 255; b += p & 255; n++;
				}
			avg = 0xFF000000 | ((int) (r / n) << 16) | ((int) (gg / n) << 8) | (int) (b / n);
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(img, "png", out);
			NativeImage ni = NativeImage.read(new ByteArrayInputStream(out.toByteArray()));
			Minecraft mc = Minecraft.getInstance();
			mc.getTextureManager().release(ID);
			mc.getTextureManager().register(ID, new DynamicTexture(() -> "brickclient_image", ni));
			w = ni.getWidth(); h = ni.getHeight();
			loaded = true;
			BrickConfig.imagePath = path;
			status = new File(path).getName() + " (" + w + "x" + h + ")";
			BrickConfig.save();
		} catch (Throwable t) {
			status = "Load failed: " + t.getClass().getSimpleName();
		}
	}

	public static void clear() {
		if (loaded) Minecraft.getInstance().getTextureManager().release(ID);
		loaded = false; BrickConfig.imagePath = ""; status = "No image"; BrickConfig.save();
	}

	/** Draws the image cover-fitted over the whole screen. */
	public static void drawCover(GuiGraphics g, int sw, int sh) {
		if (!loaded) return;
		float scale = Math.max(sw / (float) w, sh / (float) h);
		int rw = Math.min(w, Math.round(sw / scale)), rh = Math.min(h, Math.round(sh / scale));
		g.blit(RenderPipelines.GUI_TEXTURED, ID, 0, 0, (w - rw) / 2f, (h - rh) / 2f, sw, sh, rw, rh, w, h);
	}
}
