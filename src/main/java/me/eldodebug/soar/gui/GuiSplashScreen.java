package me.eldodebug.soar.gui;

import java.awt.Color;

import org.lwjgl.opengl.GL11;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.mainmenu.impl.MainScene;
import me.eldodebug.soar.gui.style.IslandUi;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.Icon;
import me.eldodebug.soar.utils.GlUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.shader.Framebuffer;

/**
 * Loading screen: a calm dark frame with the centred SOAR mark while the client loads.
 * The loading phase swaps front/back buffers many times (updateDisplay hooks in MixinMinecraft),
 * so the frame is repainted into the back buffer before EVERY swap — otherwise the logo would
 * alternate between shown and black on every updateDisplay call. The mark uses the exact same
 * position/size as the main menu's brand glyph, so the menu fade-in shows one continuous logo.
 */
public class GuiSplashScreen {

	private static GuiSplashScreen active;

	private Minecraft mc = Minecraft.getMinecraft();

	private Framebuffer framebuffer;
	private NanoVGManager nvg;

	public void draw() {

		NanoVGManager manager = new NanoVGManager();
		this.nvg = manager;

		mc.updateDisplay();
		renderFrame();
		active = this;
		mc.updateDisplay();

		Soar.getInstance().setNanoVGManager(manager);
	}

	/** Called at the head of Minecraft.updateDisplay() so every buffer swap shows the loading frame. */
	public static void redrawForDisplay() {
		GuiSplashScreen s = active;
		if(s != null) {
			s.renderFrame();
		}
	}

	/** Loading is over (main menu about to appear): stop repainting the splash. */
	public static void finish() {
		active = null;
	}

	/** Draws the loading frame (dark background + centered SOAR mark + Mew Client subtitle) at alphaMul. */
	public static void drawFrame(NanoVGManager nvg, float sw, float sh, float alphaMul) {
		float am = IslandUi.clamp01(alphaMul);
		int darkA = Math.round(255F * am);
		if(darkA > 0) {
			nvg.drawRect(0, 0, sw, sh, new Color(8, 10, 14, darkA));
		}
		int glyphA = Math.round(238F * am);
		if(glyphA > 1) {
			float size = MainScene.brandScreenSize(sw, sh);
			float y = MainScene.brandScreenY(sw, sh);
			nvg.drawCenteredTextMid(Icon.SOAR, sw * 0.5F, y, new Color(255, 255, 255, glyphA), size, Fonts.ICON);
			int subA = Math.round(150F * am);
			if(subA > 1) {
				nvg.drawCenteredTextMid("Mew Client", sw * 0.5F, y + size * 0.95F, new Color(255, 255, 255, subA), Math.max(6.5F, size * 0.17F), Fonts.MEDIUM);
			}
		}
	}

	private void renderFrame() {

		ScaledResolution sr = new ScaledResolution(mc);
		int scaleFactor = sr.getScaleFactor();
		framebuffer = GlUtils.createFrameBuffer(framebuffer);

		framebuffer.framebufferClear();
		framebuffer.bindFramebuffer(true);

		GlStateManager.matrixMode(GL11.GL_PROJECTION);
		GlStateManager.loadIdentity();
		GlStateManager.ortho(0.0D, sr.getScaledWidth(), sr.getScaledHeight(), 0.0D, 1000.0D, 3000.0D);
		GlStateManager.matrixMode(GL11.GL_MODELVIEW);
		GlStateManager.loadIdentity();
		GlStateManager.translate(0.0F, 0.0F, -2000.0F);
		GlStateManager.disableLighting();
		GlStateManager.disableFog();
		GlStateManager.disableDepth();
		GlStateManager.enableTexture2D();

		GlStateManager.color(0, 0, 0, 0);
		GlStateManager.enableBlend();
		GlStateManager.enableAlpha();
		GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);

		final float sw = sr.getScaledWidth(), sh = sr.getScaledHeight();
		nvg.setupAndDraw(() -> drawFrame(nvg, sw, sh, 1F));

		framebuffer.unbindFramebuffer();
		framebuffer.framebufferRender(sr.getScaledWidth() * scaleFactor, sr.getScaledHeight() * scaleFactor);

		GlUtils.setAlphaLimit(1);
	}
}
