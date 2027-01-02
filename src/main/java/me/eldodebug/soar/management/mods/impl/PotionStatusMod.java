package me.eldodebug.soar.management.mods.impl;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.management.event.EventTarget;
import me.eldodebug.soar.management.event.impl.EventRender2D;
import me.eldodebug.soar.management.event.impl.EventUpdate;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.mods.HUDMod;
import me.eldodebug.soar.management.mods.settings.impl.BooleanSetting;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Font;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.BufferUtils;
import org.lwjgl.nanovg.NVGPaint;
import org.lwjgl.nanovg.NanoVG;

/**
 * 自定义药水显示：每行独立玻璃胶囊 + NanoVG 药水图标 + 剩余时间条 + 贴边滑入/滑出。
 * v3 的 HUD 主题只保留原版，因此沿用旧版的非 ISLAND 分支：原版深色胶囊底 + 药水液色进度条。
 */
public class PotionStatusMod extends HUDMod {

	private static final float PILL_STIFF = 220.0F;
	private static final float PILL_DAMP = 15.5F;
	private static final float WIDTH_STIFF = 240.0F;
	private static final float WIDTH_DAMP = 16.5F;
	private static final float PILL_RADIUS = 14.0F;
	private static final float PILL_GAP = 4.0F;
	private static final float ROW_FULL = 28.0F;
	private static final float ROW_COMPACT = 20.0F;
	private static final float ICON_SIZE = 14.0F;
	private static final float LEFT_PAD = 11.0F;
	private static final float TEXT_X = 34.0F;
	private static final float RIGHT_PAD = 12.0F;
	private static final float EDGE_TOL = 9.0F;
	private static final float SLIDE_DIST = 22.0F;

	private BooleanSetting compactSetting = new BooleanSetting(TranslateText.COMPACT, this, false);
	private Collection<PotionEffect> potions;
	private final Map<String, PotionAnim> anims = new LinkedHashMap<String, PotionAnim>();
	private long lastFrameNanos;
	private float panelW = 112.0F;
	private float panelH = 28.0F;
	private boolean panelSized;
	private final MorphSpring widthSpring = new MorphSpring(WIDTH_STIFF, WIDTH_DAMP, 0.05F, 0.6F, false, 112.0F);
	private boolean anchorInit;
	private boolean anchorDirty;
	private int vAnchorMode = 1;
	private float anchorY;
	private int dockX;
	private int dockY;
	private final Map<Integer, Boolean> iconPrepared = new HashMap<Integer, Boolean>();
	private int sheetImageId = -1;
	private Object iconResourceManager;
	private boolean iconSheetTried;

	public PotionStatusMod() {
		super(TranslateText.POTION_STATUS, TranslateText.POTION_STATUS_DESCRIPTION);
	}

	@EventTarget
	public void onUpdate(EventUpdate event) {
		this.potions = this.isEditing() || this.mc.thePlayer == null
				? Arrays.asList(new PotionEffect(1, 0), new PotionEffect(10, 0))
				: this.mc.thePlayer.getActivePotionEffects();
	}

	@EventTarget
	public void onRender2D(EventRender2D event) {
		long now = System.nanoTime();
		float dt = this.lastFrameNanos == 0L ? 0.016F : Math.min(0.05F, (float) (now - this.lastFrameNanos) / 1.0E9F);
		this.lastFrameNanos = now;
		this.detectDock();
		List<Row> rows = this.updateAnimations(dt);
		float panelAlpha = 0.0F;
		for (Row row : rows) {
			if (row.alpha > panelAlpha) {
				panelAlpha = row.alpha;
			}
		}
		NanoVGManager nvg = Soar.getInstance().getNanoVGManager();
		final List<Row> drawRows = rows;
		final float drawAlpha = panelAlpha;
		final float fdt = dt;
		nvg.setupAndDraw(() -> this.drawNanoVG(nvg, drawRows, drawAlpha, fdt));
	}

	private List<Row> updateAnimations(float delta) {
		for (PotionAnim anim : this.anims.values()) {
			anim.targetActive = false;
		}
		if (this.potions != null) {
			for (PotionEffect effect : this.potions) {
				if (effect == null) {
					continue;
				}
				String key = effect.getPotionID() + ":" + effect.getAmplifier();
				PotionAnim anim = this.anims.get(key);
				if (anim == null) {
					anim = new PotionAnim();
					anim.effect = effect;
					anim.initialDuration = effect.getDuration();
					anim.dockX = this.dockX;
					anim.dockY = this.dockY;
					this.anims.put(key, anim);
				}
				anim.effect = effect;
				if (effect.getDuration() > anim.initialDuration) {
					anim.initialDuration = effect.getDuration();
				}
				anim.targetActive = true;
			}
		}

		boolean compact = this.compactSetting.isToggled();
		float baseH = compact ? ROW_COMPACT : ROW_FULL;
		ArrayList<Row> rows = new ArrayList<Row>();
		Iterator<Map.Entry<String, PotionAnim>> it = this.anims.entrySet().iterator();
		float cursor = 0.0F;
		float prevVal = 0.0F;
		while (it.hasNext()) {
			PotionAnim anim = it.next().getValue();
			if (anim.targetActive) {
				anim.presence.stiffness = PILL_STIFF;
				anim.presence.damping = PILL_DAMP;
				anim.presence.target = 1.0F;
			} else {
				anim.presence.stiffness = 120.0F;
				anim.presence.damping = 18.0F;
				anim.presence.target = 0.0F;
			}
			anim.presence.update(delta);
			if (!anim.targetActive && anim.presence.settled()) {
				it.remove();
				continue;
			}
			float v = Math.max(0.0F, anim.presence.value);
			if (v <= 0.001F && !anim.targetActive) {
				it.remove();
				continue;
			}
			Row row = new Row(anim.effect, v, baseH, anim.initialDuration, anim.dockX, anim.dockY);
			if (!rows.isEmpty()) {
				cursor += PILL_GAP * clamp01(Math.min(prevVal, v));
			}
			row.offsetY = cursor;
			rows.add(row);
			cursor += row.rowH;
			prevVal = v;
		}
		return rows;
	}

	private void drawNanoVG(NanoVGManager nvg, List<Row> rows, float panelAlpha, float dt) {
		boolean compact = this.compactSetting.isToggled();
		float baseH = compact ? ROW_COMPACT : ROW_FULL;
		float k = 1.0F - (float) Math.exp(-16.0F * dt);
		if (rows.isEmpty() || panelAlpha <= 0.012F) {
			this.widthSpring.target = 96.0F;
			this.widthSpring.update(dt);
			this.panelW += (96.0F - this.panelW) * k;
			this.panelH = baseH;
			this.setWidth((int) Math.ceil(this.panelW));
			this.setHeight((int) Math.ceil(this.panelH));
			this.updateAnchor();
			return;
		}

		float widest = 0.0F;
		float totalH = 0.0F;
		for (Row row : rows) {
			String name = this.potionName(row.effect);
			String time = Potion.getDurationString(row.effect);
			float w = compact
					? nvg.getTextWidth(name, 8.8F, Fonts.DEMIBOLD) + 7.0F + nvg.getTextWidth(time, 7.4F, Fonts.MEDIUM)
					: Math.max(nvg.getTextWidth(name, 9.2F, Fonts.DEMIBOLD), nvg.getTextWidth(time, 7.6F, Fonts.MEDIUM));
			if (w > widest) {
				widest = w;
			}
			float bottom = row.offsetY + row.rowH;
			if (bottom > totalH) {
				totalH = bottom;
			}
		}

		float targetW = clamp(widest + TEXT_X + RIGHT_PAD, 104.0F, 264.0F);
		float targetH = totalH;
		this.widthSpring.target = targetW;
		this.widthSpring.update(dt);
		if (!this.panelSized) {
			this.panelSized = true;
			this.widthSpring.value = targetW;
			this.widthSpring.velocity = 0.0F;
			this.panelW = targetW;
			this.panelH = targetH;
		} else {
			this.panelW = clamp(this.widthSpring.value, 84.0F, 272.0F);
			this.panelH = targetH;
		}
		this.setWidth((int) Math.ceil(this.panelW));
		this.setHeight((int) Math.ceil(this.panelH));
		this.updateAnchor();

		float sc = this.getScale();
		this.ensureIcons(nvg);

		for (Row row : rows) {
			float rowA = clamp01(row.alpha * 8.0F * panelAlpha);
			if (rowA <= 0.012F || row.rowH < 1.0F) {
				continue;
			}
			float[] off = this.rowOffset(row);
			if (rowA >= 0.985F && row.value > 0.92F) {
				nvg.save();
				nvg.setAlpha(rowA);
				this.drawBackground(off[0], row.offsetY + off[1], this.panelW, row.rowH, PILL_RADIUS * sc);
				nvg.setAlpha(1.0F);
				nvg.restore();
				continue;
			}
			this.drawTransitionPillBg(nvg, off[0], row.offsetY + off[1], this.panelW, row.rowH, rowA);
		}

		long ctx = nvg.getContext();
		Color ink = this.getFontColor(255);
		Color sub = this.getFontColor(188);
		nvg.save();
		nvg.translate(this.getX(), this.getY());
		NanoVG.nvgScale(ctx, sc, sc);

		for (Row row : rows) {
			float rowBgA = clamp01(row.alpha * 8.0F * panelAlpha);
			float a = clamp01((rowBgA - 0.55F) / 0.45F) * clamp01(row.alpha * 1.25F * panelAlpha);
			if (a <= 0.012F || row.rowH < 1.0F) {
				continue;
			}
			float[] off = this.rowOffset(row);
			float ox = off[0];
			float oy = off[1];
			boolean freeDock = row.dockX == 0 && row.dockY == 0;
			float blur = freeDock ? 1.0F - clamp01(row.value) : 0.0F;

			NanoVG.nvgSave(ctx);
			NanoVG.nvgScissor(ctx, ox, row.offsetY + oy, this.panelW, row.rowH);

			float cy = row.offsetY + oy + row.rowH * 0.5F;
			float sp = Math.min(1.25F, Math.max(0.0F, row.value));
			float popScale = 0.84F + 0.16F * sp;
			nvg.save();
			nvg.translate(this.panelW * 0.5F + ox, cy);
			scaleHelper(nvg, popScale);
			nvg.translate(-this.panelW * 0.5F - ox, -cy);

			this.drawPotionIcon(nvg, row.effect, ox + LEFT_PAD, cy - ICON_SIZE * 0.5F, ICON_SIZE,
					a * (freeDock ? 1.0F - 0.28F * blur : 1.0F));

			String name = this.potionName(row.effect);
			String time = Potion.getDurationString(row.effect);
			float tx = ox + TEXT_X;
			if (compact) {
				float nw = nvg.getTextWidth(name, 8.8F, Fonts.DEMIBOLD);
				this.drawSoftText(nvg, name, tx, cy - 6.1F, ink, 8.8F, Fonts.DEMIBOLD, a, blur);
				this.drawSoftText(nvg, time, tx + nw + 7.0F, cy - 5.0F, sub, 7.4F, Fonts.MEDIUM, a * 0.95F, blur);
			} else {
				this.drawSoftText(nvg, name, tx, cy - 10.4F, ink, 9.2F, Fonts.DEMIBOLD, a, blur);
				this.drawSoftText(nvg, time, tx, cy + 0.2F, sub, 7.6F, Fonts.MEDIUM, a, blur);
			}

			Color liquid = new Color(230, 236, 246);
			Potion pot = Potion.potionTypes[row.effect.getPotionID()];
			if (pot != null) {
				int lc = pot.getLiquidColor();
				int r = lc >> 16 & 0xFF;
				int g = lc >> 8 & 0xFF;
				int b = lc & 0xFF;
				if (r + g + b < 110) {
					r = Math.max(r, 210);
					g = Math.max(g, 216);
					b = Math.max(b, 226);
				}
				liquid = new Color(r, g, b);
			}

			float total = row.initialDuration <= 0 ? 1.0F : (float) row.initialDuration;
			float remain = clamp01((float) row.effect.getDuration() / total);
			if (row.effect.getDuration() >= 655000) {
				remain = 1.0F;
			}
			float barX = ox + TEXT_X;
			float barY = row.offsetY + oy + row.rowH - 4.6F;
			float barW = this.panelW - TEXT_X - RIGHT_PAD;
			if (barW > 4.0F) {
				nvg.drawRoundedRect(barX, barY, barW, 1.8F, 0.9F, withAlpha(sub, a * 0.28F));
				if (remain > 0.001F) {
					nvg.drawRoundedRect(barX, barY, Math.max(1.2F, barW * remain), 1.8F, 0.9F, withAlpha(liquid, a * 0.95F));
				}
			}

			nvg.restore();
			NanoVG.nvgRestore(ctx);
		}

		nvg.restore();
	}

	private void drawTransitionPillBg(NanoVGManager nvg, float addX, float addY, float w, float h, float alpha) {
		float sc = this.getScale();
		float x = this.getX() + addX * sc;
		float y = this.getY() + addY * sc;
		float pw = w * sc;
		float ph = h * sc;
		float rr = Math.min(PILL_RADIUS * sc, Math.min(pw, ph) * 0.5F);
		if (pw <= 0.5F || ph <= 0.5F) {
			return;
		}
		Color c = withAlpha(new Color(0, 0, 0, 100), alpha);
		if (c.getAlpha() > 2) {
			nvg.drawRoundedRect(x, y, pw, ph, rr, c);
		}
	}

	private void detectDock() {
		if (this.mc == null) {
			return;
		}
		ScaledResolution sr = new ScaledResolution(this.mc);
		float sc = this.getScale();
		float w = this.panelW * sc;
		float h = this.panelH * sc;
		float left = this.getX();
		float right = (float) sr.getScaledWidth() - ((float) this.getX() + w);
		float top = this.getY();
		float bottom = (float) sr.getScaledHeight() - ((float) this.getY() + h);
		this.dockX = left <= EDGE_TOL ? -1 : (right <= EDGE_TOL ? 1 : 0);
		this.dockY = top <= EDGE_TOL ? -1 : (bottom <= EDGE_TOL ? 1 : 0);
	}

	private void updateAnchor() {
		if (this.mc == null) {
			return;
		}
		ScaledResolution sr = new ScaledResolution(this.mc);
		float viewH = sr.getScaledHeight();
		float sc = this.getScale();
		float nowH = this.panelH * sc;
		if (this.isDragging()) {
			this.anchorDirty = true;
			return;
		}
		if (!this.anchorInit || this.anchorDirty) {
			this.anchorInit = true;
			this.anchorDirty = false;
			float top = this.getY();
			if (top <= EDGE_TOL) {
				this.vAnchorMode = 0;
				this.anchorY = top;
			} else if (viewH - (top + nowH) <= EDGE_TOL) {
				this.vAnchorMode = 2;
				this.anchorY = top + nowH;
			} else {
				this.vAnchorMode = 1;
				this.anchorY = top + nowH * 0.5F;
			}
		}
		float newTop = this.vAnchorMode == 0 ? this.anchorY : (this.vAnchorMode == 2 ? this.anchorY - nowH : this.anchorY - nowH * 0.5F);
		this.setY(Math.round(newTop));
	}

	private float[] rowOffset(Row row) {
		float e = row.value;
		float ox = 0.0F;
		float oy = 0.0F;
		if (row.dockX < 0) {
			ox = -SLIDE_DIST * (1.0F - e);
		} else if (row.dockX > 0) {
			ox = SLIDE_DIST * (1.0F - e);
		}
		if (row.dockY < 0) {
			oy = -SLIDE_DIST * (1.0F - e);
		} else if (row.dockY > 0) {
			oy = SLIDE_DIST * (1.0F - e);
		}
		return new float[] { ox, oy };
	}

	private void drawSoftText(NanoVGManager nvg, String text, float x, float y, Color color, float size, Font font, float alpha, float blur) {
		if (text == null || text.isEmpty() || alpha <= 0.012F) {
			return;
		}
		nvg.drawText(text, x, y, withAlpha(color, alpha), size, font);
	}

	private void ensureIcons(NanoVGManager nvg) {
		Object rm = this.mc.getResourceManager();
		if (this.iconResourceManager != rm) {
			this.iconResourceManager = rm;
			this.iconSheetTried = false;
			this.iconPrepared.clear();
			long ctx = nvg.getContext();
			if (this.sheetImageId > 0) {
				try {
					NanoVG.nvgDeleteImage(ctx, this.sheetImageId);
				} catch (Throwable ignored) {
				}
			}
			this.sheetImageId = -1;
		}
		if (!this.iconSheetTried) {
			this.iconSheetTried = true;
			try {
				InputStream is = this.mc.getResourceManager()
						.getResource(new ResourceLocation("textures/gui/container/inventory.png")).getInputStream();
				BufferedImage sheet = ImageIO.read(is);
				try {
					is.close();
				} catch (Throwable ignored) {
				}
				if (sheet != null) {
					this.sheetImageId = this.createImage(nvg, sheet.getWidth(), sheet.getHeight(), sheet);
				}
			} catch (Throwable ignored) {
			}
		}
	}

	private int createImage(NanoVGManager nvg, int w, int h, BufferedImage sheet) {
		if (w <= 0 || h <= 0) {
			return -1;
		}
		ByteBuffer bb = BufferUtils.createByteBuffer(w * h * 4);
		for (int y = 0; y < h; ++y) {
			for (int x = 0; x < w; ++x) {
				int p = sheet.getRGB(x, y);
				bb.put((byte) (p >> 16 & 0xFF));
				bb.put((byte) (p >> 8 & 0xFF));
				bb.put((byte) (p & 0xFF));
				bb.put((byte) (p >> 24 & 0xFF));
			}
		}
		bb.flip();
		return NanoVG.nvgCreateImageRGBA(nvg.getContext(), w, h, 7, bb);
	}

	private void drawPotionIcon(NanoVGManager nvg, PotionEffect effect, float x, float y, float size, float alpha) {
		if (effect == null || alpha <= 0.01F) {
			return;
		}
		Potion potion = Potion.potionTypes[effect.getPotionID()];
		long ctx = nvg.getContext();
		if (potion != null && this.sheetImageId > 0) {
			int index = potion.getStatusIconIndex();
			int ix = index % 8 * 18;
			int iy = 198 + index / 8 * 18;
			float scale = size / 18.0F;
			NVGPaint paint = NVGPaint.calloc();
			try {
				NanoVG.nvgImagePattern(ctx, x - (float) ix * scale, y - (float) iy * scale,
						256.0F * scale, 256.0F * scale, 0.0F, this.sheetImageId, alpha, paint);
				NanoVG.nvgBeginPath(ctx);
				NanoVG.nvgRoundedRect(ctx, x, y, size, size, size * 0.24F);
				NanoVG.nvgFillPaint(ctx, paint);
				NanoVG.nvgFill(ctx);
				NanoVG.nvgClosePath(ctx);
			} finally {
				paint.free();
			}
			return;
		}
		nvg.drawRoundedRect(x + size * 0.12F, y + size * 0.12F, size * 0.76F, size * 0.76F, size * 0.22F,
				new Color(230, 236, 246, Math.round(110.0F * clamp01(alpha))));
	}

	private String potionName(PotionEffect effect) {
		Potion potion = Potion.potionTypes[effect.getPotionID()];
		if (potion == null) {
			return "?";
		}
		String name = I18n.format(potion.getName(), new Object[0]);
		int amp = effect.getAmplifier();
		if (amp >= 1 && amp <= 3) {
			name = name + " " + I18n.format("enchantment.level." + (amp + 1), new Object[0]);
		}
		return name;
	}

	private static float easeOutCubic(float t) {
		t = clamp01(t);
		float u = 1.0F - t;
		return 1.0F - u * u * u;
	}

	private static float clamp01(float v) {
		return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
	}

	private static float clamp(float v, float a, float b) {
		return v < a ? a : (v > b ? b : v);
	}

	private static Color withAlpha(Color color, float mul) {
		return new Color(color.getRed(), color.getGreen(), color.getBlue(),
				Math.max(0, Math.min(255, Math.round((float) color.getAlpha() * clamp01(mul)))));
	}

	private static void scaleHelper(NanoVGManager nvg, float s) {
		NanoVG.nvgScale(nvg.getContext(), s, s);
	}

	private static final class MorphSpring {
		float value;
		float velocity;
		float target;
		float stiffness;
		float damping;
		final float valueEpsilon;
		final float velocityEpsilon;
		final boolean zeroClamp;

		MorphSpring(float stiffness, float damping, float ve, float velEps, boolean zeroClamp, float initial) {
			this.stiffness = stiffness;
			this.damping = damping;
			this.valueEpsilon = ve;
			this.velocityEpsilon = velEps;
			this.zeroClamp = zeroClamp;
			this.value = initial;
			this.target = initial;
		}

		void update(float dt) {
			if (this.value == this.target && this.velocity == 0.0F) {
				return;
			}
			int steps = Math.max(1, Math.min(64, (int) Math.ceil(dt * 240.0F)));
			float h = dt / (float) steps;
			for (int i = 0; i < steps; ++i) {
				float accel = this.stiffness * (this.target - this.value) - this.damping * this.velocity;
				this.velocity += accel * h;
				this.value += this.velocity * h;
			}
			if (this.zeroClamp && this.target == 0.0F && this.value <= 0.0F) {
				this.value = 0.0F;
				this.velocity = 0.0F;
			}
			if (Math.abs(this.target - this.value) < this.valueEpsilon && Math.abs(this.velocity) < this.velocityEpsilon) {
				this.value = this.target;
				this.velocity = 0.0F;
			}
		}

		boolean settled() {
			return this.value == this.target && this.velocity == 0.0F;
		}
	}

	private static final class Row {
		private final PotionEffect effect;
		private final float value;
		private final float alpha;
		private final float rowH;
		private final int initialDuration;
		private final int dockX;
		private final int dockY;
		private float offsetY;

		private Row(PotionEffect effect, float value, float baseH, int initialDuration, int dockX, int dockY) {
			this.effect = effect;
			this.value = value;
			this.alpha = clamp01(value);
			this.rowH = baseH * Math.max(0.0F, value);
			this.initialDuration = initialDuration;
			this.dockX = dockX;
			this.dockY = dockY;
		}
	}

	private static final class PotionAnim {
		private PotionEffect effect;
		private boolean targetActive;
		private int initialDuration;
		private int dockX;
		private int dockY;
		private final MorphSpring presence = new MorphSpring(PILL_STIFF, PILL_DAMP, 0.002F, 0.02F, true, 0.0F);
	}
}
