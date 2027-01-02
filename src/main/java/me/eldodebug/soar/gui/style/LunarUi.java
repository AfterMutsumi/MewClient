package me.eldodebug.soar.gui.style;

import java.awt.Color;

import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;

/**
 * Armored-glass surfaces shared by the account and personalisation drawers.
 * The main menu already blurs and parallaxes the wallpaper; these plates stay
 * translucent, outline-free and pill-shaped so the blurred backdrop shows through,
 * matching the floating island language instead of opaque rectangular slabs.
 */
public final class LunarUi {

	public static final Color INK = new Color(241, 244, 251);
	public static final Color DIM = new Color(186, 195, 211);
	public static final Color MUTED = new Color(136, 146, 165);
	public static final Color LINE = new Color(255, 255, 255, 20);
	public static final Color FIELD = new Color(255, 255, 255, 14);

	private LunarUi() {}

	/** Frosted acrylic plate: soft falloff shadow, large rounded corners, no outline. */
	public static void panel(NanoVGManager nvg, float x, float y, float width, float height) {
		float r = Math.min(28F, Math.min(width, height) * 0.16F);
		nvg.save();
		nvg.setAlpha(1F);
		nvg.drawShadow(x, y, width, height, r, 11);
		nvg.restore();
		nvg.drawVerticalGradientRoundedRect(x, y, width, height, r,
				new Color(20, 23, 32, 146), new Color(11, 13, 20, 132));
		// A quiet top wash reads as acrylic depth; it has no hard edge and no outline.
		nvg.drawVerticalGradientRoundedRect(x + r * 0.35F, y + 1.5F, width - r * 0.7F,
				Math.min(96F, height * 0.36F), r * 0.65F, new Color(255, 255, 255, 13), new Color(255, 255, 255, 0));
	}

	public static void divider(NanoVGManager nvg, float x, float y, float width) {
		nvg.drawRoundedRect(x, y, width, 0.7F, 0.35F, LINE);
	}

	public static void field(NanoVGManager nvg, float x, float y, float width, float height, boolean focused) {
		Color fill = focused
				? IslandUi.mix(new Color(255, 255, 255, 20), IslandUi.withAlpha(IslandUi.accent(), 62), 0.55F)
				: new Color(255, 255, 255, 16);
		nvg.drawRoundedRect(x, y, width, height, height * 0.5F, fill);
	}

	public static void button(NanoVGManager nvg, float x, float y, float width, float height, float hover, boolean enabled, boolean primary) {
		hover = Math.min(1.25F, Math.max(0F, hover));
		float r = height * 0.5F;
		if(primary) {
			Color accent = IslandUi.accent();
			Color fill = enabled
					? IslandUi.mix(IslandUi.withAlpha(accent, 92), IslandUi.withAlpha(accent, 138), IslandUi.clamp01(hover))
					: new Color(255, 255, 255, 20);
			nvg.drawRoundedRect(x, y, width, height, r, fill);
		}else {
			Color fill = enabled ? IslandUi.mix(new Color(255, 255, 255, 18), new Color(255, 255, 255, 34), IslandUi.clamp01(hover))
					: new Color(255, 255, 255, 8);
			nvg.drawRoundedRect(x, y, width, height, r, fill);
		}
	}

	public static void label(NanoVGManager nvg, String text, float x, float centerY) {
		IslandUi.text(nvg, text, x, centerY, DIM, 8.2F, Fonts.DEMIBOLD);
	}
}
