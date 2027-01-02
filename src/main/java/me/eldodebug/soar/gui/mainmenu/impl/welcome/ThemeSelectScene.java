package me.eldodebug.soar.gui.mainmenu.impl.welcome;

import java.awt.Color;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.mainmenu.GuiSoarMainMenu;
import me.eldodebug.soar.gui.mainmenu.MainMenuScene;
import me.eldodebug.soar.gui.style.IslandUi;
import me.eldodebug.soar.gui.style.SpringAnim;
import me.eldodebug.soar.management.color.AccentColor;
import me.eldodebug.soar.management.color.Theme;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.MaterialIcons;
import me.eldodebug.soar.utils.animation.normal.Animation;
import me.eldodebug.soar.utils.animation.normal.Direction;
import me.eldodebug.soar.utils.animation.normal.other.DecelerateAnimation;
import me.eldodebug.soar.utils.buffer.ScreenAlpha;
import me.eldodebug.soar.utils.mouse.MouseUtils;
import me.eldodebug.soar.utils.mouse.Scroll;
import me.eldodebug.soar.utils.render.BlurUtils;
import net.minecraft.client.gui.ScaledResolution;

public class ThemeSelectScene extends MainMenuScene {

	private int x, y, width, height;
	
	private Animation fadeAnimation;
	private SpringAnim nextHoverSpring = new SpringAnim();
	private long animLastNanos;
	private float frameDt = 0.016F;
	private ScreenAlpha screenAlpha = new ScreenAlpha();
	private Scroll scroll = new Scroll();
	private Theme currentTheme = Theme.DARK;
	
	public ThemeSelectScene(GuiSoarMainMenu parent) {
		super(parent);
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
		height = 146;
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
			this.setCurrentScene(this.getSceneByClass(AccentColorSelectScene.class));
		}
	}
	
	private void drawNanoVG(int mouseX, int mouseY) {
		
		Soar instance = Soar.getInstance();
		NanoVGManager nvg = instance.getNanoVGManager();
		AccentColor currentColor = instance.getColorManager().getCurrentColor();
		Color accent = currentColor != null ? currentColor.getColor1() : IslandUi.FALLBACK_ACCENT;
		
		float offsetX = 0;
		int index = 1;
		
		IslandUi.panel(nvg, x, y, width, height, 8F, 1F);
		IslandUi.textCentered(nvg, "Choose a theme", x + width * 0.5F, y + 15F, IslandUi.INK, 9.4F, Fonts.DEMIBOLD);
		nvg.drawRoundedRect(x + 14F, y + 26F, width - 28F, 0.8F, 0.4F, new Color(255, 255, 255, 20));
		
		scroll.onScroll();
		scroll.onAnimation();
		
		nvg.save();
		nvg.scissor(x, y + 30, width, height - 34);
		nvg.translate(scroll.getValue(), 0);
		
		for(Theme t : Theme.values()) {
			
			t.getAnimation().setAnimation(currentTheme.equals(t) ? 1.0F : 0.0F, 16);
			float sel = t.getAnimation().getValue();
			
			drawModMenuExample(x + offsetX + 14, y + 40, t);
			if(sel > 0.01F) {
				nvg.drawOutlineRoundedRect(x + offsetX + 14 - 1F, y + 40 - 1F, 92F, 58F, 12F, 1.8F, IslandUi.withAlpha(accent, Math.round(sel * 255F)));
				nvg.drawCircle(x + offsetX + 14 + 90F - 8F, y + 40 + 8F, 4F, IslandUi.withAlpha(accent, Math.round(sel * 255F)));
				IslandUi.glyph(nvg, MaterialIcons.CHECK, x + offsetX + 14 + 90F - 8F, y + 40 + 8F, IslandUi.withAlpha(Color.WHITE, Math.round(sel * 255F)), 6.4F);
			}
			IslandUi.textCentered(nvg, IslandUi.fit(nvg, t.getName(), 7.4F, Fonts.MEDIUM, 88F), x + offsetX + 14 + 45F, y + 105F, currentTheme.equals(t) ? IslandUi.INK : IslandUi.DIM, 7.4F, currentTheme.equals(t) ? Fonts.DEMIBOLD : Fonts.MEDIUM);
			
			offsetX+=102;
			index++;
		}
		
		scroll.setMaxScroll((index - 3.58F) * 102);
		
		nvg.restore();
		
		boolean hover = MouseUtils.isInside(mouseX, mouseY, x + width - 86, y + height - 26, 80, 20);
		nextHoverSpring.update(hover ? 1F : 0F, 200F, 21F, frameDt);
		IslandUi.primaryButton(nvg, x + width - 86, y + height - 26, 80, 20, nextHoverSpring.value, true, 1F);
		IslandUi.textCentered(nvg, "Next", x + width - 86 + 40F, y + height - 16F, IslandUi.primaryInk(true), 8.0F, Fonts.DEMIBOLD);
	}
	
	private void drawModMenuExample(float x, float y, Theme theme) {
		
		NanoVGManager nvg = Soar.getInstance().getNanoVGManager();
		
		float width = 90;
		float height = 56;
		float offsetY = 0;
		
		nvg.drawVerticalGradientRoundedRect(x, y, width, height, 6F, IslandUi.withAlpha(theme.getNormalBackgroundColor(), 242), IslandUi.withAlpha(theme.getNormalBackgroundColor(), 206));
		nvg.drawOutlineRoundedRect(x + 0.5F, y + 0.5F, width - 1F, height - 1F, 6F, 1F, new Color(255, 255, 255, 26));
		nvg.drawRoundedRectVarying(x + 1F, y + 1F, 6F, height - 2F, 5F, 0, 5F, 0, theme.getDarkBackgroundColor());
		nvg.drawCircle(x + 4F, y + 14F, 1.5F, IslandUi.accent());
		
		for(int i = 0; i < 3; i++) {
			nvg.drawRoundedRect(x + 11F, y + offsetY + 8F, width - 16F, 10F, 5F, theme.getDarkBackgroundColor());
			nvg.drawCircle(x + 16F, y + offsetY + 13F, 3F, theme.getNormalBackgroundColor());
			nvg.drawRoundedRect(x + 22F, y + offsetY + 11.5F, 28F, 3F, 1.5F, theme.getNormalBackgroundColor());
			offsetY+=15;
		}
	}
	
	@Override
	public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
		
		float offsetX = scroll.getValue();
		
		for(Theme t : Theme.values()) {
			
			if(MouseUtils.isInside(mouseX, mouseY, x + offsetX + 14, y + 42, 90, 56) && mouseButton == 0) {
				currentTheme = t;
			}
			
			offsetX+=102;
		}
		
		if(MouseUtils.isInside(mouseX, mouseY, x + width - 86, y + height - 26, 80, 20) && mouseButton == 0) {
			Soar.getInstance().getColorManager().setTheme(currentTheme);
			fadeAnimation.setDirection(Direction.BACKWARDS);
		}
	}
}