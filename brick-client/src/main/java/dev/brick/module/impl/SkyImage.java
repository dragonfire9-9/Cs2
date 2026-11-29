package dev.brick.module.impl;

import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.setting.Setting.*;
import dev.brick.util.ImageManager;

public class SkyImage extends Module {
	public final Bool title = add(new Bool("Use As Title Background", true));
	public final Num dim = add(new Num("Background Dim", 0, 0.8, 0.05, 0.25, ""));
	public final Bool tint = add(new Bool("Tint Sky From Image", false));
	final Action imp = add(new Action("Import Image...", ImageManager::pick));
	final Action clear = add(new Action("Clear Image", ImageManager::clear));
	final Info file = add(new Info("Image", ImageManager::status));
	final Info note = add(new Info("Note", () -> "In-world skybox drawing is not in this build"));

	public SkyImage() { super("Sky Image", "Import an image for your menu and sky tint", Category.VISUALS); }
}
