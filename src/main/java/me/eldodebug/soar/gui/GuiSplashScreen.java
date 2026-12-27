package me.eldodebug.soar.gui;

import java.awt.Color;

import org.lwjgl.opengl.GL11;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.Icon;
import me.eldodebug.soar.utils.GlUtils;
import me.eldodebug.soar.utils.animation.normal.Animation;
import me.eldodebug.soar.utils.animation.normal.Direction;
import me.eldodebug.soar.utils.animation.normal.other.DecelerateAnimation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.shader.Framebuffer;

public class GuiSplashScreen {

	private Minecraft mc = Minecraft.getMinecraft();

	private Framebuffer framebuffer;
	
	private Animation fadeAnimation;
	
	public void draw() {
		
		NanoVGManager nvg = new NanoVGManager();
		
		if(fadeAnimation == null) {
			fadeAnimation = new DecelerateAnimation(1000, 1);
			fadeAnimation.setDirection(Direction.FORWARDS);
			fadeAnimation.reset();
		}
		
		mc.updateDisplay();
		
		while (!fadeAnimation.isDone(Direction.FORWARDS)) {
			mc.updateDisplay();
			// 启动画面期间放大/还原窗口：立刻同步 Minecraft 尺寸、ScaledResolution 和离屏 FBO。
			try {
				int displayW = org.lwjgl.opengl.Display.getWidth();
				int displayH = org.lwjgl.opengl.Display.getHeight();
				if(displayW > 0 && displayH > 0 && (displayW != mc.displayWidth || displayH != mc.displayHeight)) {
					((me.eldodebug.soar.injection.interfaces.IMixinMinecraft) mc).resizeWindow(displayW, displayH);
				}
			} catch (Throwable ignored) {}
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
	        
			nvg.setupAndDraw(() -> {
				nvg.drawRect(0, 0, sr.getScaledWidth(), sr.getScaledHeight(), Color.BLACK);
				nvg.drawCenteredText(Icon.SOAR, sr.getScaledWidth() / 2, (sr.getScaledHeight() / 2) - (nvg.getTextHeight(Icon.SOAR, 130, Fonts.ICON) / 2) - 1, new Color(255, 255, 255, (int) (fadeAnimation.getValue() * 255)), 130, Fonts.ICON);
			});
			
	        framebuffer.unbindFramebuffer();
	        framebuffer.framebufferRender(sr.getScaledWidth() * scaleFactor, sr.getScaledHeight() * scaleFactor);
			
			GlUtils.setAlphaLimit(1);
    		
    		mc.updateDisplay();
		}
		
		Soar.getInstance().setNanoVGManager(nvg);
	}
}
