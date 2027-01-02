package me.eldodebug.soar.management.mods.impl;

import org.lwjgl.LWJGLException;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;

import me.eldodebug.soar.injection.interfaces.IMixinMinecraft;
import me.eldodebug.soar.logger.SoarLogger;
import me.eldodebug.soar.management.event.EventTarget;
import me.eldodebug.soar.management.event.impl.EventPreRenderTick;
import me.eldodebug.soar.management.event.impl.EventToggleFullscreen;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.mods.Mod;
import me.eldodebug.soar.management.mods.ModCategory;

public class BorderlessFullscreenMod extends Mod {

	private int prevX, prevY, prevWidth, prevHeight;
	
	private long fullscreenTime = -1;
	
	public BorderlessFullscreenMod() {
		super(TranslateText.BORDERLESS_FULSCREEN, TranslateText.BORDERLESS_FULLSCREEN_DESCRIPTION, ModCategory.OTHER);
	}

	@EventTarget
	public void onRenderTick(EventPreRenderTick event) {
		if(fullscreenTime != -1 && System.currentTimeMillis() - fullscreenTime >= 100) {
			fullscreenTime = -1;
			
			if(mc.inGameHasFocus) {
				mc.mouseHelper.grabMouseCursor();
			}
		}
	}
	
	@EventTarget
	public void onFullscreenToggle(EventToggleFullscreen event) {
		event.setApplyState(false);
		setBorderlessFullscreen(event.getState());
	}
	
	@Override
	public void onEnable() {
		super.onEnable();
		
		if(mc.isFullScreen()) {
			setBorderlessFullscreen(true);
		}
	}
	
	@Override
	public void onDisable() {
		super.onDisable();
		
		if(mc.isFullScreen()) {
			setBorderlessFullscreen(false);
			mc.toggleFullscreen();
			mc.toggleFullscreen();
		}
	}
	
	/**
	 * Display.setDisplayMode() 会销毁并重建窗口，重建后的无边框窗口不会自动套上可调整大小/最大化样式；
	 * 而 Display.setResizable(true) 在内部状态已是 true 时会直接返回不应用样式，所以必须 false→true 强制重套一次。
	 */
	private void forceResizableStyle() {
		Display.setResizable(false);
		Display.setResizable(true);
	}

	private void setBorderlessFullscreen(boolean state) {
		try {
			System.setProperty("org.lwjgl.opengl.Window.undecorated", Boolean.toString(state));
			Display.setFullscreen(false);
			// 无边框模式下也保持窗口可调整大小：缩小后还能重新拖大/最大化，不必只能靠 F11 恢复
			Display.setResizable(true);

			if(state) {
				prevX = Display.getX();
				prevY = Display.getY();
				prevWidth = mc.displayWidth;
				prevHeight = mc.displayHeight;
				Display.setDisplayMode(new DisplayMode(Display.getDesktopDisplayMode().getWidth(), Display.getDesktopDisplayMode().getHeight()));
				Display.setLocation(0, 0);
				forceResizableStyle();
				((IMixinMinecraft)mc).resizeWindow(Display.getDesktopDisplayMode().getWidth(), Display.getDesktopDisplayMode().getHeight());
			}
			else {
				Display.setDisplayMode(new DisplayMode(prevWidth, prevHeight));
				Display.setLocation(prevX, prevY);
				forceResizableStyle();
				((IMixinMinecraft)mc).resizeWindow(prevWidth, prevHeight);

				if(mc.inGameHasFocus) {
					mc.mouseHelper.ungrabMouseCursor();
					fullscreenTime = System.currentTimeMillis();
				}
			}
		}
		catch(LWJGLException error) {
			SoarLogger.error("Could not totggle borderless fullscreen", error);
		}
	}
}
