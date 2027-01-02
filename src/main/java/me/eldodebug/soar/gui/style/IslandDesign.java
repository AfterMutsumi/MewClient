package me.eldodebug.soar.gui.style;

import java.awt.Color;

import org.lwjgl.nanovg.NVGPaint;
import org.lwjgl.nanovg.NanoVG;

import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Font;

/**
 * Shared island design language taken from MewIslandMod's VANILLA branch.
 *
 * <p>Geometry: 40 high capsules, 14 corner radius, 9 padding, 24 icon disc and 6 gap.
 * Surface: one flat dark fill (10, 12, 18, 66), a soft shadow and white ink /
 * white-200 sub text. Hover, focus and selection only stack the same dark layer;
 * they never introduce an accent hue, gradient fill, outline or edge flash.</p>
 */
public final class IslandDesign {

	public static final float BASE_H = 40F;
	public static final float RADIUS = 14F;
	public static final float PAD = 9F;
	public static final float DISC_D = 24F;
	public static final float ICON_GAP = 7F;
	public static final float TEXT_X = PAD + DISC_D + ICON_GAP;
	public static final float GAP = 6F;
	public static final float SEED_W = 28F;
	public static final Color INK = new Color(255, 255, 255, 255);
	public static final Color SUB = new Color(255, 255, 255, 200);
	public static final Color FILL = new Color(10, 12, 18, 66);
	public static final Color DISC_TOP = new Color(255, 255, 255, 58);
	public static final Color DISC_BOTTOM = new Color(255, 255, 255, 26);

	private IslandDesign() {}

	public static float clamp01(float v) {
		return v < 0F ? 0F : (v > 1F ? 1F : v);
	}

	public static float clamp(float v, float min, float max) {
		return v < min ? min : (v > max ? max : v);
	}

	public static int clampAlpha(int a) {
		return a < 0 ? 0 : (a > 255 ? 255 : a);
	}

	public static Color withAlpha(Color c, int alpha) {
		if(c == null) return null;
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), clampAlpha(alpha));
	}

	public static Color scaleAlpha(Color c, float factor) {
		if(c == null) return null;
		return withAlpha(c, Math.round(c.getAlpha() * clamp01(factor)));
	}

	public static Color mix(Color a, Color b, float t) {
		t = clamp01(t);
		return new Color(
				(int) (a.getRed() + (b.getRed() - a.getRed()) * t),
				(int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
				(int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t),
				clampAlpha((int) (a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t)));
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

	/** Same smoothstep fit as the island: geometry rises from a to b, bouncing is avoided. */
	public static float fit(float raw, float a, float b) {
		float t = clamp01((raw - a) / Math.max(0.0001F, b - a));
		return t * t * (3F - 2F * t);
	}

	/** Right info panel reveals once its spring width reaches 80% -> 95% of full width. */
	public static float contentFit(float rawWidth, float fullWidth) {
		if(fullWidth <= 1F) return clamp01(rawWidth);
		return fit(rawWidth, fullWidth * 0.80F, fullWidth * 0.95F);
	}

	/** Continuous spring: semi-implicit Euler in 240Hz substeps, state carries across target changes. */
	public static final class Spring {
		public float value, velocity, target;
		public final float stiffness, damping, valueEpsilon, velocityEpsilon;
		public final boolean zeroClamp;

		public Spring(float stiffness, float damping, float valueEpsilon, float velocityEpsilon) {
			this(stiffness, damping, valueEpsilon, velocityEpsilon, true);
		}

		public Spring(float stiffness, float damping, float valueEpsilon, float velocityEpsilon, boolean zeroClamp) {
			this.stiffness = stiffness;
			this.damping = damping;
			this.valueEpsilon = valueEpsilon;
			this.velocityEpsilon = velocityEpsilon;
			this.zeroClamp = zeroClamp;
		}

		public void update(float dt) {
			if(value == target && velocity == 0F) return;
			int steps = Math.max(1, Math.min(64, (int) Math.ceil(dt * 240F)));
			float h = dt / steps;
			for(int i = 0; i < steps; i++) {
				float accel = stiffness * (target - value) - damping * velocity;
				velocity += accel * h;
				value += velocity * h;
			}
			if(zeroClamp && target == 0F && value <= 0F) {
				value = 0F;
				velocity = 0F;
			}
			if(Math.abs(target - value) < valueEpsilon && Math.abs(velocity) < velocityEpsilon) {
				value = target;
				velocity = 0F;
			}
		}

		public void snapTo(float next) {
			value = next;
			target = next;
			velocity = 0F;
		}

		public boolean settled() {
			return value == target && velocity == 0F;
		}
	}

	/** One flat vanilla layer plus a soft shadow, alphaMul used for closing/disabled states. */
	public static void capsuleBg(NanoVGManager nvg, float x, float y, float w, float h, float radius, float alphaMul) {
		if(nvg == null || w <= 1F || h <= 1F) return;
		float am = clamp01(alphaMul);
		if(am <= 0.008F) return;
		radius = Math.max(0F, Math.min(radius, Math.min(w, h) * 0.5F));
		nvg.save();
		nvg.setAlpha(am);
		nvg.drawShadow(x, y, w, h, radius, 7);
		nvg.restore();
		nvg.drawRoundedRect(x, y, w, h, radius, scaleAlpha(FILL, am));
	}

	/** Stack the same vanilla dark layer: extraLayers 0 = one layer, 1 = two, 2 = three. */
	public static void capsule(NanoVGManager nvg, float x, float y, float w, float h, float radius, float extraLayers, float opacity) {
		float am = clamp01(opacity);
		extraLayers = clamp(extraLayers, 0F, 2F);
		if(am <= 0.002F || w <= 1F || h <= 1F) return;
		radius = Math.max(0F, Math.min(radius, Math.min(w, h) * 0.5F));
		nvg.save();
		nvg.setAlpha(am);
		nvg.drawShadow(x, y, w, h, radius, 7);
		nvg.restore();
		nvg.drawRoundedRect(x, y, w, h, radius, scaleAlpha(FILL, am));
		for(int i = 0; i < 2 && extraLayers > 0.001F; i++) {
			float part = Math.min(1F, extraLayers);
			nvg.drawRoundedRect(x, y, w, h, radius, scaleAlpha(FILL, am * part));
			extraLayers -= part;
		}
	}

	public static void softCapsule(NanoVGManager nvg, float x, float y, float w, float h, float radius, float hover, float enabled, float opacity) {
		float hov = clamp01(hover);
		capsule(nvg, x, y, w, h, radius, hov, opacity * (enabled > 0.5F ? 1F : 0.55F));
	}

	public static void primaryCapsule(NanoVGManager nvg, float x, float y, float w, float h, float radius, float hover, boolean enabled, float opacity) {
		float hov = clamp01(hover);
		capsule(nvg, x, y, w, h, radius, 1F + hov, opacity * (enabled ? 1F : 0.45F));
	}

	public static void inputCapsule(NanoVGManager nvg, float x, float y, float w, float h, float radius, float focus, float opacity) {
		float f = clamp01(focus);
		capsule(nvg, x, y, w, h, radius, f, opacity);
	}

	/** White icon disc: 58 -> 26 alpha diagonal gradient, white-248 glyph. */
	public static void iconDisc(NanoVGManager nvg, float cx, float cy, float diameter, String glyph, Font font, float brightness, float opacity) {
		float a = clamp01(opacity);
		if(a <= 0.008F || diameter <= 0.5F) return;
		float r = diameter * 0.5F;
		drawGradientDisc(nvg, cx, cy, r, scaleAlpha(DISC_TOP, a), scaleAlpha(DISC_BOTTOM, a));
		if(glyph != null && !glyph.isEmpty()) {
			nvg.drawCenteredTextMid(glyph, cx, cy, withAlpha(Color.WHITE, Math.round(248F * a)), diameter * 0.62F, font);
		}
	}

	private static void drawGradientDisc(NanoVGManager nvg, float cx, float cy, float r, Color c1, Color c2) {
		long ctx = nvg.getContext();
		NVGPaint paint = NVGPaint.calloc();
		try {
			NanoVG.nvgBeginPath(ctx);
			NanoVG.nvgCircle(ctx, cx, cy, r);
			NanoVG.nvgLinearGradient(ctx, cx - r, cy - r, cx + r, cy + r, nvg.getColor(c1), nvg.getColor(c2), paint);
			NanoVG.nvgFillPaint(ctx, paint);
			NanoVG.nvgFill(ctx);
			NanoVG.nvgClosePath(ctx);
		} finally {
			paint.free();
		}
	}

	/** 9-direction soft-focus text from the island lyric transition (color stays, no white fog). */
	public static void blurredTextMid(NanoVGManager nvg, String text, float x, float y, Color c, float size, Font font, float blur) {
		if(text == null || text.isEmpty() || c == null || c.getAlpha() <= 0) return;
		if(blur <= 0.05F) { nvg.drawTextMid(text, x, y, c, size, font); return; }
		float rad = Math.min(2.7F, blur * 1.65F);
		int baseA = c.getAlpha();
		for(int iy = -1; iy <= 1; iy++) {
			for(int ix = -1; ix <= 1; ix++) {
				if(ix == 0 && iy == 0) continue;
				float w = (ix == 0 || iy == 0) ? 0.14F : 0.075F;
				int a = Math.round(baseA * w);
				if(a > 1) nvg.drawTextMid(text, x + ix * rad, y + iy * rad * 0.85F, withAlpha(c, a), size, font);
			}
		}
		nvg.drawTextMid(text, x, y, withAlpha(c, Math.round(baseA * 0.30F)), size, font);
	}

	public static void blurredTextCentered(NanoVGManager nvg, String text, float cx, float y, Color c, float size, Font font, float blur) {
		if(text == null || text.isEmpty() || c == null || c.getAlpha() <= 0) return;
		if(blur <= 0.05F) { nvg.drawCenteredTextMid(text, cx, y, c, size, font); return; }
		float rad = Math.min(2.7F, blur * 1.65F);
		int baseA = c.getAlpha();
		for(int iy = -1; iy <= 1; iy++) {
			for(int ix = -1; ix <= 1; ix++) {
				if(ix == 0 && iy == 0) continue;
				float w = (ix == 0 || iy == 0) ? 0.14F : 0.075F;
				int a = Math.round(baseA * w);
				if(a > 1) nvg.drawCenteredTextMid(text, cx + ix * rad, y + iy * rad * 0.85F, withAlpha(c, a), size, font);
			}
		}
		nvg.drawCenteredTextMid(text, cx, y, withAlpha(c, Math.round(baseA * 0.30F)), size, font);
	}
}
