package me.eldodebug.soar.ui.comp.impl.field;

import java.awt.Color;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.style.IslandDesign;
import me.eldodebug.soar.gui.style.IslandUi;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.utils.ColorUtils;
import me.eldodebug.soar.utils.TimerUtils;
import me.eldodebug.soar.utils.animation.simple.SimpleAnimation;

public class CompMainMenuTextBox extends CompTextBoxBase {

	private Color backgroundColor, fontColor;
	private TimerUtils timer = new TimerUtils();
	
	private SimpleAnimation animation = new SimpleAnimation();
	
	private String title = null;
	private String icon = null;
	
	public CompMainMenuTextBox(float x, float y, float width, float height) {
		super(x, y, width, height);
		this.backgroundColor = Color.WHITE;
		this.fontColor = Color.WHITE;
	}
	
	public CompMainMenuTextBox() {
		super(0, 0, 0, 0);
		this.backgroundColor = Color.WHITE;
		this.fontColor = Color.WHITE;
	}
	
	@Override
	public void draw(int mouseX, int mouseY, float partialTicks) {
		
		Soar instance = Soar.getInstance();
		NanoVGManager nvg = instance.getNanoVGManager();
		
		float height = this.getHeight();
		float cx = this.getX();
		float cy = this.getY() + height / 2F;
		int selectionEnd = this.getSelectionEnd();
		int cursorPosition = this.getCursorPosition();
		String text = this.getText();
		boolean focused = this.isFocused();
		boolean hasPlaceholder = icon != null && title != null;
		float basePad = hasPlaceholder ? 21F : 11F;

		float font = Math.max(6.8F, Math.min(8.2F, height * 0.36F));
		float textW = nvg.getTextWidth(text, font, Fonts.REGULAR);
		float available = this.getWidth() - basePad - 8F;
		float addX = textW > available ? available - textW : 0F;

	    animation.setAnimation(!focused && text.isEmpty() ? 1.0F : 0.0F, 16);
	    Color accent = IslandUi.accent();
		float radius = height * 0.5F;

		invalidateOriginal(nvg, cx, this.getY(), this.getWidth(), height, radius, accent, focused);
		
		if(hasPlaceholder && text.isEmpty()) {
			float iconX = cx + 12F;
			nvg.drawCenteredTextMid(icon, iconX, cy, IslandUi.MUTED, 8.6F, Fonts.ICON);
			nvg.save();
			nvg.translate((animation.getValue() * 8F) - 8F, 0F);
			nvg.drawTextMid(IslandUi.fit(nvg, title, font, Fonts.REGULAR, available), cx + 21F, cy, ColorUtils.applyAlpha(IslandUi.DIM, (int) (animation.getValue() * 185)), font, Fonts.REGULAR);
			nvg.restore();
		}
		
		nvg.save();
		nvg.intersectScissor(cx + 1F, this.getY() + 1F, this.getWidth() - 2F, height - 2F);
		
		float textLeft = cx + basePad + addX;
		
		if(cursorPosition != selectionEnd) {
			
			int start = selectionEnd > cursorPosition ? cursorPosition : selectionEnd;
			int end = selectionEnd > cursorPosition ? selectionEnd : cursorPosition;
			
			float selectionWidth = nvg.getTextWidth(text.substring(start, end), font, Fonts.REGULAR);
			float offset = nvg.getTextWidth(text.substring(0, start), font, Fonts.REGULAR);
			
			if(selectionWidth != 0) {
				nvg.drawRoundedRect(textLeft + offset - 1F, cy - 6F, selectionWidth + 2F, 12F, 3F, new Color(255, 255, 255, 90));
			}
		}
		
		nvg.drawTextMid(text, textLeft, cy, fontColor, font, Fonts.REGULAR);
		
		if(timer.delay(600)) {
			
			float position = nvg.getTextWidth(text, font, Fonts.REGULAR) - nvg.getTextWidth(text.substring(cursorPosition), font, Fonts.REGULAR);
			
			if(focused && cursorPosition == selectionEnd) {
				nvg.drawRoundedRect(textLeft + position, cy - 6F, 1.1F, 12F, 0.55F, Color.WHITE);
			}
			
			if(timer.delay(1200)) {
				timer.reset();
			}
		}
		
		nvg.restore();
	}

	private void invalidateOriginal(NanoVGManager nvg, float x, float y, float width, float height, float radius, Color accent, boolean focused) {
		float r = Math.min(IslandDesign.RADIUS, Math.min(radius, Math.min(width, height) * 0.5F));
		IslandDesign.inputCapsule(nvg, x, y, width, height, r, focused ? 0.85F : 0F, 1F);
	}

	@Override
	public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
		super.mouseClicked(mouseX, mouseY, mouseButton);
	}
	
	@Override
	public void keyTyped(char typedChar, int keyCode) {
		super.keyTyped(typedChar, keyCode);
	}
	
	public void setEmptyText(String icon, String title) {
		this.icon = icon;
		this.title = title;
	}

	public Color getBackgroundColor() {
		return backgroundColor;
	}

	public void setBackgroundColor(Color backgroundColor) {
		this.backgroundColor = backgroundColor;
	}

	public Color getFontColor() {
		return fontColor;
	}

	public void setFontColor(Color fontColor) {
		this.fontColor = fontColor;
	}
}
