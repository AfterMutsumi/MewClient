package me.eldodebug.soar.gui.style;

import java.awt.Color;

import org.lwjgl.nanovg.NVGPaint;
import org.lwjgl.nanovg.NanoVG;

import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Font;
import me.eldodebug.soar.management.nanovg.font.Fonts;

/**
 * Fracture UI: shared drawing helpers for the geometric, cut-corner visual language.
 *
 * <p>Every plate is built from the same asymmetric chamfer (top-right + bottom-left cuts),
 * so the main menu, account screens and in-game HUD widgets share one silhouette family.</p>
 */
public final class FractureUi {

	public static final Color INK = new Color(240, 243, 250);
	public static final Color DIM = new Color(164, 172, 190);
	public static final Color FAINT = new Color(255, 255, 255, 30);
	public static final Color GLASS = new Color(8, 10, 17, 214);
	public static final Color GLASS_SOFT = new Color(8, 10, 17, 168);
	public static final Color GLASS_LIGHT = new Color(12, 15, 24, 190);

	private FractureUi() {}

	// ---------- math ----------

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

	public static float easeOutBack(float t) {
		t = clamp01(t);
		float c1 = 1.35F;
		float c3 = c1 + 1F;
		float u = t - 1F;
		return 1F + c3 * u * u * u + c1 * u * u;
	}

	// ---------- colour ----------

	public static Color withAlpha(Color c, int alpha) {
		if(c == null) return null;
		int a = alpha < 0 ? 0 : (alpha > 255 ? 255 : alpha);
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
	}

	public static Color mix(Color a, Color b, float t) {
		t = clamp01(t);
		return new Color(
				(int) (a.getRed() + (b.getRed() - a.getRed()) * t),
				(int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
				(int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t),
				(int) (a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t));
	}

	/** Display face for Latin strings, MiSans fallback when the string contains CJK. */
	public static Font display(String text) {
		if(text == null) return Fonts.CHAKRA_SEMIBOLD;
		for(int i = 0; i < text.length(); i++) {
			char ch = text.charAt(i);
			if(ch > 0x7E) return Fonts.DEMIBOLD;
		}
		return Fonts.CHAKRA_SEMIBOLD;
	}

	public static Font displayBold(String text) {
		if(text == null) return Fonts.CHAKRA_BOLD;
		for(int i = 0; i < text.length(); i++) {
			char ch = text.charAt(i);
			if(ch > 0x7E) return Fonts.DEMIBOLD;
		}
		return Fonts.CHAKRA_BOLD;
	}

	// ---------- polygons ----------

	public static float[] chamfer(float x, float y, float w, float h, float cutTR, float cutBL) {
		float tr = Math.min(cutTR, Math.min(w, h) * 0.5F);
		float bl = Math.min(cutBL, Math.min(w, h) * 0.5F);
		return new float[] {
			x, y,
			x + w - tr, y,
			x + w, y + tr,
			x + w, y + h,
			x + bl, y + h,
			x, y + h - bl
		};
	}

	public static float[] chamferAlt(float x, float y, float w, float h, float cutTL, float cutBR) {
		float tl = Math.min(cutTL, Math.min(w, h) * 0.5F);
		float br = Math.min(cutBR, Math.min(w, h) * 0.5F);
		return new float[] {
			x + tl, y,
			x + w, y,
			x + w, y + h - br,
			x + w - br, y + h,
			x, y + h,
			x, y + tl
		};
	}

	public static void pathPoly(long ctx, float[] pts) {
		if(pts == null || pts.length < 6) return;
		NanoVG.nvgBeginPath(ctx);
		NanoVG.nvgMoveTo(ctx, pts[0], pts[1]);
		for(int i = 2; i < pts.length; i += 2) {
			NanoVG.nvgLineTo(ctx, pts[i], pts[i + 1]);
		}
		NanoVG.nvgClosePath(ctx);
	}

	public static void fillPoly(NanoVGManager nvg, long ctx, float[] pts, Color color) {
		pathPoly(ctx, pts);
		NanoVG.nvgFillColor(ctx, nvg.getColor(color));
		NanoVG.nvgFill(ctx);
	}

	public static void strokePoly(NanoVGManager nvg, long ctx, float[] pts, float width, Color color) {
		pathPoly(ctx, pts);
		NanoVG.nvgStrokeWidth(ctx, width);
		NanoVG.nvgStrokeColor(ctx, nvg.getColor(color));
		NanoVG.nvgStroke(ctx);
	}

	public static void fillPolyGradient(NanoVGManager nvg, long ctx, float[] pts, float x0, float y0, float x1, float y1, Color a, Color b) {
		NVGPaint paint = NVGPaint.create();
		pathPoly(ctx, pts);
		NanoVG.nvgFillPaint(ctx, NanoVG.nvgLinearGradient(ctx, x0, y0, x1, y1, nvg.getColor(a), nvg.getColor(b), paint));
		NanoVG.nvgFill(ctx);
	}

	public static void strokePolyGradient(NanoVGManager nvg, long ctx, float[] pts, float width, float x0, float y0, float x1, float y1, Color a, Color b) {
		NVGPaint paint = NVGPaint.create();
		pathPoly(ctx, pts);
		NanoVG.nvgStrokeWidth(ctx, width);
		NanoVG.nvgStrokePaint(ctx, NanoVG.nvgLinearGradient(ctx, x0, y0, x1, y1, nvg.getColor(a), nvg.getColor(b), paint));
		NanoVG.nvgStroke(ctx);
	}

	public static void fillChamfer(NanoVGManager nvg, float x, float y, float w, float h, float cut, Color color) {
		fillPoly(nvg, nvg.getContext(), chamfer(x, y, w, h, cut, cut), color);
	}

	public static void fillChamfer(NanoVGManager nvg, float x, float y, float w, float h, float cutTR, float cutBL, Color color) {
		fillPoly(nvg, nvg.getContext(), chamfer(x, y, w, h, cutTR, cutBL), color);
	}

	public static void strokeChamfer(NanoVGManager nvg, float x, float y, float w, float h, float cut, float width, Color color) {
		strokePoly(nvg, nvg.getContext(), chamfer(x, y, w, h, cut, cut), width, color);
	}

	public static void strokeChamfer(NanoVGManager nvg, float x, float y, float w, float h, float cutTR, float cutBL, float width, Color color) {
		strokePoly(nvg, nvg.getContext(), chamfer(x, y, w, h, cutTR, cutBL), width, color);
	}

	public static void fillChamferGradient(NanoVGManager nvg, float x, float y, float w, float h, float cut, Color a, Color b) {
		fillPolyGradient(nvg, nvg.getContext(), chamfer(x, y, w, h, cut, cut), x, y, x + w, y + h, a, b);
	}

	public static void fillChamferGradientH(NanoVGManager nvg, float x, float y, float w, float h, float cut, Color a, Color b) {
		fillPolyGradient(nvg, nvg.getContext(), chamfer(x, y, w, h, cut, cut), x, y, x + w, y, a, b);
	}

	public static void fillChamferAlt(NanoVGManager nvg, float x, float y, float w, float h, float cut, Color color) {
		fillPoly(nvg, nvg.getContext(), chamferAlt(x, y, w, h, cut, cut), color);
	}

	public static void strokeChamferAlt(NanoVGManager nvg, float x, float y, float w, float h, float cut, float width, Color color) {
		strokePoly(nvg, nvg.getContext(), chamferAlt(x, y, w, h, cut, cut), width, color);
	}

	public static void line(NanoVGManager nvg, long ctx, float x0, float y0, float x1, float y1, float width, Color color) {
		NanoVG.nvgBeginPath(ctx);
		NanoVG.nvgMoveTo(ctx, x0, y0);
		NanoVG.nvgLineTo(ctx, x1, y1);
		NanoVG.nvgStrokeWidth(ctx, width);
		NanoVG.nvgStrokeColor(ctx, nvg.getColor(color));
		NanoVG.nvgStroke(ctx);
	}

	public static void gradientLine(NanoVGManager nvg, long ctx, float x0, float y0, float x1, float y1, float width, Color a, Color b) {
		NVGPaint paint = NVGPaint.create();
		NanoVG.nvgBeginPath(ctx);
		NanoVG.nvgMoveTo(ctx, x0, y0);
		NanoVG.nvgLineTo(ctx, x1, y1);
		NanoVG.nvgStrokeWidth(ctx, width);
		NanoVG.nvgStrokePaint(ctx, NanoVG.nvgLinearGradient(ctx, x0, y0, x1, y1, nvg.getColor(a), nvg.getColor(b), paint));
		NanoVG.nvgStroke(ctx);
	}

	/** Small rotating triangle shard used as the fracture motif. */
	public static void triangle(NanoVGManager nvg, long ctx, float cx, float cy, float size, float angleRad, Color color) {
		NanoVG.nvgBeginPath(ctx);
		for(int i = 0; i < 3; i++) {
			double ang = angleRad + i * (Math.PI * 2.0 / 3.0);
			float px = cx + (float) Math.cos(ang) * size;
			float py = cy + (float) Math.sin(ang) * size;
			if(i == 0) NanoVG.nvgMoveTo(ctx, px, py);
			else NanoVG.nvgLineTo(ctx, px, py);
		}
		NanoVG.nvgClosePath(ctx);
		NanoVG.nvgFillColor(ctx, nvg.getColor(color));
		NanoVG.nvgFill(ctx);
	}

	/** Corner crop marks: short L-shaped brackets at the four corners of a box. */
	public static void cornerMarks(NanoVGManager nvg, long ctx, float x, float y, float w, float h, float len, float width, Color color) {
		line(nvg, ctx, x, y + len, x, y, width, color);
		line(nvg, ctx, x, y, x + len, y, width, color);
		line(nvg, ctx, x + w, y + h - len, x + w, y + h, width, color);
		line(nvg, ctx, x + w, y + h, x + w - len, y + h, width, color);
	}

	// ---------- tracked typography ----------

	public static float trackedWidth(NanoVGManager nvg, String text, float size, Font font, float tracking) {
		float w = 0F;
		for(int i = 0; i < text.length(); i++) {
			char ch = text.charAt(i);
			if(ch == ' ') {
				w += size * 0.42F + tracking;
				continue;
			}
			w += nvg.getTextWidth(String.valueOf(ch), size, font) + tracking;
		}
		return w - (text.length() > 0 ? tracking : 0F);
	}

	public static void drawTrackedLeft(NanoVGManager nvg, String text, float x, float centerY, Color color, float size, Font font, float tracking) {
		for(int i = 0; i < text.length(); i++) {
			char ch = text.charAt(i);
			if(ch == ' ') {
				x += size * 0.42F + tracking;
				continue;
			}
			String s = String.valueOf(ch);
			nvg.drawTextMid(s, x, centerY, color, size, font);
			x += nvg.getTextWidth(s, size, font) + tracking;
		}
	}

	public static void drawTrackedRight(NanoVGManager nvg, String text, float rightX, float centerY, Color color, float size, Font font, float tracking) {
		drawTrackedLeft(nvg, text, rightX - trackedWidth(nvg, text, size, font, tracking), centerY, color, size, font, tracking);
	}

	public static void drawTrackedCentered(NanoVGManager nvg, String text, float centerX, float centerY, Color color, float size, Font font, float tracking) {
		drawTrackedLeft(nvg, text, centerX - trackedWidth(nvg, text, size, font, tracking) * 0.5F, centerY, color, size, font, tracking);
	}

	public static String ellipsize(NanoVGManager nvg, String text, float size, Font font, float maxWidth) {
		if(text == null) return "";
		if(nvg.getTextWidth(text, size, font) <= maxWidth) return text;
		String trimmed = text;
		while(trimmed.length() > 1 && nvg.getTextWidth(trimmed + "…", size, font) > maxWidth) {
			trimmed = trimmed.substring(0, trimmed.length() - 1);
		}
		return trimmed + "…";
	}
}
