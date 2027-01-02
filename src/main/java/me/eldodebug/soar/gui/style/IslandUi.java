package me.eldodebug.soar.gui.style;

import java.awt.Color;

import org.lwjgl.nanovg.NVGPaint;
import org.lwjgl.nanovg.NanoVG;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.management.color.AccentColor;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Font;
import me.eldodebug.soar.management.nanovg.font.Fonts;

/**
 * Shared main-menu surfaces: the same tone as the in-game island — one
 * translucent black fill, a soft shadow and no visible outline.
 */
public final class IslandUi {

	public static final Color INK = new Color(255, 255, 255, 255);
	public static final Color DIM = new Color(255, 255, 255, 200);
	public static final Color MUTED = new Color(255, 255, 255, 150);
	public static final Color FALLBACK_ACCENT = new Color(120, 170, 255);
	public static final Font BODY = Fonts.MEDIUM;
	public static final Font STRONG = Fonts.DEMIBOLD;

	private IslandUi() {}

	public static float clamp01(float v) {
		return v < 0F ? 0F : (v > 1F ? 1F : v);
	}

	public static float clamp(float v, float min, float max) {
		return v < min ? min : (v > max ? max : v);
	}

	public static float easeOutCubic(float t) {
		t = clamp01(t);
		float u = 1F - t;
		return 1F - u * u * u;
	}

	public static float easeInOutCubic(float t) {
		t = clamp01(t);
		return t < 0.5F ? 4F * t * t * t : 1F - (float) Math.pow(-2F * t + 2F, 3) / 2F;
	}

	public static int alpha255(int alpha) {
		return alpha < 0 ? 0 : (alpha > 255 ? 255 : alpha);
	}

	public static Color withAlpha(Color c, int alpha) {
		if(c == null) return null;
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha255(alpha));
	}

	public static Color scaleAlpha(Color c, float factor) {
		return withAlpha(c, Math.round(c.getAlpha() * clamp01(factor)));
	}

	public static Color mix(Color a, Color b, float t) {
		t = clamp01(t);
		return new Color(
				(int) (a.getRed() + (b.getRed() - a.getRed()) * t),
				(int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
				(int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t),
				alpha255((int) (a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t)));
	}

	public static Color lighten(Color c, float amount) {
		return mix(c, INK, clamp01(amount));
	}

	public static Color darken(Color c, float amount) {
		return mix(c, new Color(6, 8, 12, c.getAlpha()), clamp01(amount));
	}

	public static Color accent() {
		AccentColor current = Soar.getInstance().getColorManager().getCurrentColor();
		return current != null ? current.getColor1() : FALLBACK_ACCENT;
	}

	public static Color accent2() {
		AccentColor current = Soar.getInstance().getColorManager().getCurrentColor();
		return current != null ? current.getColor2() : new Color(120, 210, 255);
	}

	// ---------- text ----------

	public static void text(NanoVGManager nvg, String value, float x, float centerY, Color color, float size, Font font) {
		if(value == null || value.isEmpty() || color.getAlpha() <= 0) return;
		nvg.drawTextMid(value, x, centerY, color, size, font);
	}

	public static void textCentered(NanoVGManager nvg, String value, float centerX, float centerY, Color color, float size, Font font) {
		if(value == null || value.isEmpty() || color.getAlpha() <= 0) return;
		nvg.drawCenteredTextMid(value, centerX, centerY, color, size, font);
	}

	public static void textRight(NanoVGManager nvg, String value, float rightX, float centerY, Color color, float size, Font font) {
		if(value == null || value.isEmpty() || color.getAlpha() <= 0) return;
		nvg.drawTextMid(value, rightX - nvg.getTextWidth(value, size, font), centerY, color, size, font);
	}

	public static void glyph(NanoVGManager nvg, String glyph, float centerX, float centerY, Color color, float size) {
		if(glyph == null || glyph.isEmpty() || color.getAlpha() <= 0) return;
		nvg.drawCenteredTextMid(glyph, centerX, centerY, color, size, Fonts.MATERIAL);
	}

	public static String fit(NanoVGManager nvg, String value, float size, Font font, float maxWidth) {
		if(value == null) return "";
		if(nvg.getTextWidth(value, size, font) <= maxWidth) return value;
		String cut = value;
		while(cut.length() > 1 && nvg.getTextWidth(cut + "…", size, font) > maxWidth) {
			cut = cut.substring(0, cut.length() - 1);
		}
		return cut + "…";
	}

	// ---------- surfaces ----------

	public static void panel(NanoVGManager nvg, float x, float y, float width, float height, float radius) {
		panel(nvg, x, y, width, height, radius, 1F);
	}

	/** Single dark glass plate: island tone, no outline, no gradient. */
	public static void panel(NanoVGManager nvg, float x, float y, float width, float height, float radius, float opacity) {
		IslandDesign.capsuleBg(nvg, x, y, width, height, Math.min(radius, Math.min(width, height) * 0.5F), opacity);
	}

	public static void panelHover(NanoVGManager nvg, float x, float y, float width, float height, float radius, float hover, float opacity) {
		hover = clamp01(hover);
		opacity = clamp01(opacity);
		if(opacity <= 0.002F || hover <= 0.002F) return;
		radius = Math.min(radius, Math.min(width, height) * 0.5F);
		IslandDesign.capsule(nvg, x, y, width, height, radius, hover, opacity * hover);
	}

	/** A quiet round icon plate, no glow, no outline. */
	public static void badge(NanoVGManager nvg, float cx, float cy, float radius, String glyph, Color accent, float hover, float opacity, float iconSize) {
		hover = clamp01(hover);
		opacity = clamp01(opacity);
		if(opacity <= 0.002F) return;
		IslandDesign.iconDisc(nvg, cx, cy, radius * 2F, glyph, Fonts.MATERIAL, hover * 0.25F, opacity);
	}

	/** Original capsule chrome button with a centred 24u white icon disc (top-right wallpaper / close). */
	public static void topButton(NanoVGManager nvg, float x, float y, float width, float height, String glyph, float hover, Color accent, boolean danger, float opacity) {
		hover = clamp01(hover);
		opacity = clamp01(opacity);
		float r = Math.min(IslandDesign.RADIUS, Math.min(width, height) * 0.5F);
		IslandDesign.capsule(nvg, x, y, width, height, r, hover, opacity);
		float d = Math.min(IslandDesign.DISC_D, Math.min(width, height) - 4F);
		IslandDesign.iconDisc(nvg, x + width * 0.5F, y + height * 0.5F, d, glyph, Fonts.MATERIAL, 0F, opacity);
	}

	/** Primary action: accent-tinted frosted glass in the island tone, white label. */
	public static void primaryButton(NanoVGManager nvg, float x, float y, float width, float height, float hover, boolean enabled, float opacity) {
		hover = clamp01(hover);
		opacity = clamp01(opacity);
		if(opacity <= 0.002F) return;
		float r = Math.min(IslandDesign.RADIUS, height * 0.5F);
		IslandDesign.primaryCapsule(nvg, x, y, width, height, r, hover, enabled, opacity);
	}

	public static Color primaryInk(boolean enabled) {
		return enabled ? INK : new Color(255, 255, 255, 90);
	}

	public static void softButton(NanoVGManager nvg, float x, float y, float width, float height, float hover, boolean enabled, float opacity) {
		softButton(nvg, x, y, width, height, hover, enabled, opacity, height);
	}

	public static void softButton(NanoVGManager nvg, float x, float y, float width, float height, float hover, boolean enabled, float opacity, float round) {
		hover = clamp01(hover);
		opacity = clamp01(opacity);
		if(opacity <= 0.002F) return;
		float r = Math.min(IslandDesign.RADIUS, Math.min(round, height) * 0.5F);
		IslandDesign.softCapsule(nvg, x, y, width, height, r, hover, enabled ? 1F : 0F, opacity);
	}

	// ---------- onboarding / loading message ----------

	public static void messageCapsule(NanoVGManager nvg, float sw, float sh, String message, float fade, String glyph, boolean spinner) {
		fade = clamp01(fade);
		if(fade <= 0.002F) return;
		nvg.drawRect(0F, 0F, sw, sh, new Color(0, 0, 0, Math.round(46F * fade)));
		float size = 9.2F;
		float textW = nvg.getTextWidth(message, size, STRONG);
		float width = clamp(textW + 64F, 170F, Math.min(520F, sw - 30F));
		float height = 40F;
		float radius = IslandDesign.RADIUS;
		float x = (sw - width) * 0.5F;
		float y = (sh - height) * 0.5F - 4F + (1F - easeOutCubic(fade)) * 8F;
		panel(nvg, x, y, width, height, radius, fade);
		float bx = x + IslandDesign.PAD + IslandDesign.DISC_D * 0.5F, by = y + height * 0.5F;
		if(!spinner) {
			IslandDesign.iconDisc(nvg, bx, by, IslandDesign.DISC_D, glyph, Fonts.MATERIAL, 0.15F, fade);
		}else {
			drawSpinnerRing(nvg, bx, by, 9F, fade);
		}
		String fitted = fit(nvg, message, size, STRONG, width - IslandDesign.TEXT_X - 14F);
		text(nvg, fitted, x + IslandDesign.TEXT_X, by, scaleAlpha(INK, fade), size, STRONG);
	}

	private static void drawSpinnerRing(NanoVGManager nvg, float cx, float cy, float radius, float fade) {
		float ang = (System.currentTimeMillis() % 950L) / 950F * 360F;
		nvg.drawArc(cx, cy, radius, 0F, 360F, 1.2F, new Color(255, 255, 255, Math.round(50F * fade)));
		nvg.drawArc(cx, cy, radius, ang, ang + 95F, 1.7F, scaleAlpha(INK, fade));
	}

	public static void dots(NanoVGManager nvg, float centerX, float centerY, int count, int active, float fade) {
		fade = clamp01(fade);
		if(count <= 0 || fade <= 0.002F) return;
		float gap = 9F;
		float total = (count - 1) * gap;
		for(int i = 0; i < count; i++) {
			float cx = centerX - total * 0.5F + i * gap;
			if(i == active) {
				nvg.drawRoundedRect(cx - 4.5F, centerY - 1.5F, 9F, 3F, 1.5F, scaleAlpha(INK, fade));
			}else {
				nvg.drawCircle(cx, centerY, 1.8F, scaleAlpha(new Color(255, 255, 255, 140), fade));
			}
		}
	}
}
