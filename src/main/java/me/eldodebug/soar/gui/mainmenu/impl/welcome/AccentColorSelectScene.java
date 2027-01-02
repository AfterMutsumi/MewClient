package me.eldodebug.soar.gui.mainmenu.impl.welcome;

import java.awt.Color;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.mainmenu.GuiSoarMainMenu;
import me.eldodebug.soar.gui.mainmenu.MainMenuScene;
import me.eldodebug.soar.gui.style.IslandUi;
import me.eldodebug.soar.gui.style.SpringAnim;
import me.eldodebug.soar.management.color.AccentColor;
import me.eldodebug.soar.management.color.ColorManager;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.MaterialIcons;
import me.eldodebug.soar.utils.ColorUtils;
import me.eldodebug.soar.utils.animation.normal.Animation;
import me.eldodebug.soar.utils.animation.normal.Direction;
import me.eldodebug.soar.utils.animation.normal.other.DecelerateAnimation;
import me.eldodebug.soar.utils.buffer.ScreenAlpha;
import me.eldodebug.soar.utils.mouse.MouseUtils;
import me.eldodebug.soar.utils.mouse.Scroll;
import me.eldodebug.soar.utils.render.BlurUtils;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.util.ResourceLocation;

public class AccentColorSelectScene extends MainMenuScene {

	private int x, y, width, height;
	
	private AccentColor currentColor;
	
	private Animation fadeAnimation;
	private SpringAnim nextHoverSpring = new SpringAnim();
	private long animLastNanos;
	private float frameDt = 0.016F;
	private ScreenAlpha screenAlpha = new ScreenAlpha();
	
	private Scroll scroll = new Scroll();
	
	public AccentColorSelectScene(GuiSoarMainMenu parent) {
		super(parent);
		
		currentColor = Soar.getInstance().getColorManager().getColorByName("Default");
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks) {
		
		ScaledResolution sr = new ScaledResolution(mc);
		long animNow = System.nanoTime();
		if(animLastNanos != 0L) {
			frameDt = Math.min(0.1F, Math.max(0.00001F, (animNow - animLastNanos) / 1000000000F));
		}
		animLastNanos = animNow;
		
		width = 280;
		height = 172;
		x = sr.getScaledWidth() / 2 - (width / 2);
		y = sr.getScaledHeight() / 2 - (height / 2);
		
		if(fadeAnimation == null) {
			fadeAnimation = new DecelerateAnimation(800, 1);
			fadeAnimation.setDirection(Direction.FORWARDS);
			fadeAnimation.reset();
		}
		
		BlurUtils.drawBlurScreen(14);
		
		screenAlpha.wrap(() -> drawNanoVG(mouseX, mouseY), fadeAnimation.getValueFloat());
		
		if(fadeAnimation.isDone(Direction.BACKWARDS)) {
			// The launcher already hands us a signed-in session (see AccountManager#adoptLauncherSession),
			// so the first-run "Finally, let's login to Minecraft!" prompt and the login form it led to
			// are skipped entirely. Theme + accent color stay, then straight to the finish message.
			this.setCurrentScene(this.getSceneByClass(LastMessageScene.class));
		}
	}
	
	private void drawNanoVG(int mouseX, int mouseY) {
		
		Soar instance = Soar.getInstance();
		NanoVGManager nvg = instance.getNanoVGManager();
		ColorManager colorManager = instance.getColorManager();
		Color accent = currentColor != null ? currentColor.getColor1() : IslandUi.FALLBACK_ACCENT;
		
		int offsetX = 0;
		int offsetY = 0;
		int index = 1;
		
		IslandUi.panel(nvg, x, y, width, height, 8F, 1F);
		IslandUi.textCentered(nvg, "Choose an accent color", x + width * 0.5F, y + 15F, IslandUi.INK, 9.4F, Fonts.DEMIBOLD);
		nvg.drawRoundedRect(x + 14F, y + 26F, width - 28F, 0.8F, 0.4F, new Color(255, 255, 255, 20));
		
		// preview card: an island mock tinted with the picked accent
		float px = x + width - 108, py = y + 40;
		nvg.drawVerticalGradientRoundedRect(px, py, 96F, 96F, 8F, new Color(255, 255, 255, 12), new Color(255, 255, 255, 4));
		nvg.drawOutlineRoundedRect(px + 0.5F, py + 0.5F, 95F, 95F, 8F, 1F, new Color(255, 255, 255, 26));
		drawExampleHud(px, py, 96F, 96F, currentColor);
		
		scroll.onScroll();
		scroll.onAnimation();
		
		nvg.save();
		nvg.scissor(x, y + 30, width, height - 30);
		nvg.translate(0, scroll.getValue());
		
		for(AccentColor color : colorManager.getColors()) {
			
			float cx = x + offsetX + 10 + 16F, cy = y + offsetY + 40 + 16F;
			nvg.drawGradientCircle(cx, cy, 14.5F, color.getColor1(), color.getColor2());
			nvg.drawOutlineRoundedRect(cx - 14.5F, cy - 14.5F, 29F, 29F, 14.5F, 1F, new Color(255, 255, 255, Math.round(36F + 90F * color.getAnimation().getValue())));
			
			color.getAnimation().setAnimation(color.equals(currentColor) ? 1.0F : 0.0F, 16);
			float sel = color.getAnimation().getValue();
			if(sel > 0.01F) {
				nvg.drawOutlineRoundedRect(cx - 17.5F, cy - 17.5F, 35F, 35F, 17.5F, 1.6F, new Color(255, 255, 255, Math.round(sel * 235F)));
				IslandUi.glyph(nvg, MaterialIcons.CHECK, cx, cy, new Color(255, 255, 255, Math.round(sel * 255F)), 11F);
			}
			
			offsetX+=40;
			
			if(index % 4 == 0) {
				offsetX = 0;
				offsetY+=40;
			}
			
			index++;
		}
		
		scroll.setMaxScroll(Math.max(0, offsetY - (height - 82)));
		
		nvg.restore();
		
		boolean hover = MouseUtils.isInside(mouseX, mouseY, x + width - 86, y + height - 26, 80, 20);
		nextHoverSpring.update(hover ? 1F : 0F, 200F, 21F, frameDt);
		IslandUi.primaryButton(nvg, x + width - 86, y + height - 26, 80, 20, nextHoverSpring.value, true, 1F);
		IslandUi.textCentered(nvg, "Next", x + width - 86 + 40F, y + height - 16F, IslandUi.primaryInk(true), 8.0F, Fonts.DEMIBOLD);
	}
	
	@Override
	public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
		
		Soar instance = Soar.getInstance();
		ColorManager colorManager = instance.getColorManager();
		
		int offsetX = 0;
		int offsetY = (int) scroll.getValue();
		int index = 1;
		
		for(AccentColor color : colorManager.getColors()) {
			
			if(MouseUtils.isInside(mouseX, mouseY, x, y + 28, width, height - 28)
					&& MouseUtils.isInside(mouseX, mouseY, x + offsetX + 10, y + offsetY + 40, 32, 32) && mouseButton == 0) {
				currentColor = color;
			}
			
			offsetX+=40;
			
			if(index % 4 == 0) {
				offsetX = 0;
				offsetY+=40;
			}
			
			index++;
		}
		
		if(MouseUtils.isInside(mouseX, mouseY, x + width - 86, y + height - 26, 80, 20) && mouseButton == 0) {
			Soar.getInstance().getColorManager().setCurrentColor(currentColor);
			fadeAnimation.setDirection(Direction.BACKWARDS);
		}
	}
	
	private void drawExampleHud(float px, float py, float pw, float ph, AccentColor accentColor) {

		NanoVGManager nvg = Soar.getInstance().getNanoVGManager();

		float w = 76F, h = 34F;
		float ex = px + (pw - w) * 0.5F, ey = py + (ph - h) * 0.5F;

		IslandUi.panel(nvg, ex, ey, w, h, h * 0.5F);
		float cy = ey + h * 0.5F;
		nvg.drawGradientCircle(ex + 16F, cy, 8.5F, accentColor.getColor1(), accentColor.getColor2());
		nvg.drawOutlineRoundedRect(ex + 16F - 8.5F, cy - 8.5F, 17F, 17F, 8.5F, 1F, new Color(255, 255, 255, 70));
		nvg.drawCircle(ex + 16F, cy, 2.2F, new Color(10, 12, 17, 180));
		nvg.drawRoundedRect(ex + 30F, cy - 5F, 26F, 3.4F, 1.7F, new Color(255, 255, 255, 235));
		nvg.drawRoundedRect(ex + 30F, cy + 2F, 17F, 3F, 1.5F, new Color(255, 255, 255, 140));
		nvg.drawRoundedRect(ex + 30F, cy + 8.5F, 34F, 1.6F, 0.8F, new Color(255, 255, 255, 34));
		nvg.drawRoundedRect(ex + 30F, cy + 8.5F, 13F, 1.6F, 0.8F, accentColor.getColor1());
	}
}