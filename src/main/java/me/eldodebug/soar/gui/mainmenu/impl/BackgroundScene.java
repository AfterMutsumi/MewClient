package me.eldodebug.soar.gui.mainmenu.impl;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import javax.imageio.ImageIO;

import org.lwjgl.BufferUtils;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.mainmenu.GuiSoarMainMenu;
import me.eldodebug.soar.gui.modmenu.CategoryIslandRenderer;
import me.eldodebug.soar.gui.mainmenu.MainMenuScene;
import me.eldodebug.soar.gui.style.IslandDesign;
import me.eldodebug.soar.gui.style.IslandUi;
import me.eldodebug.soar.gui.style.SpringAnim;
import me.eldodebug.soar.management.file.FileManager;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.language.UiText;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.MaterialIcons;
import me.eldodebug.soar.management.notification.NotificationType;
import me.eldodebug.soar.management.profile.mainmenu.BackgroundManager;
import me.eldodebug.soar.management.profile.mainmenu.impl.Background;
import me.eldodebug.soar.management.profile.mainmenu.impl.CustomBackground;
import me.eldodebug.soar.management.profile.mainmenu.impl.DefaultBackground;
import me.eldodebug.soar.utils.Multithreading;
import me.eldodebug.soar.utils.file.FileUtils;
import me.eldodebug.soar.utils.mouse.MouseUtils;
import me.eldodebug.soar.utils.mouse.Scroll;
import net.minecraft.client.gui.ScaledResolution;

/**
 * Wallpaper and background personalisation, built like the in-game island.
 *
 * <p>The card grows directly out of the real wallpaper button rectangle (v10 motion): the
 * button's square shell expands into the compact card, its image disc glides into the card
 * header, and the close button dissolves under the growing glass. Closing reverses the morph
 * back into the wallpaper button. The horizontal size keeps the island's 240/18 bounce; the
 * height follows the soft eased heightCurve so the card never balloons vertically, and content
 * blooms with the island's 180/22 presence once the shell is nearly full size.</p>
 *
 * <p>Two separate cards live inside the shell: the wallpaper card (grid, scrolling, add/remove)
 * and the background effects card (dim overlay and blur sliders together on one card). The small
 * header pill switches between them with a horizontal page slide and a height spring.</p>
 */
public class BackgroundScene extends MainMenuScene {

	private static final int VIEW_WALLPAPER = 0;
	private static final int VIEW_EFFECTS = 1;

	private static final float PANEL_W = 228F;
	private static final float PAD = IslandDesign.PAD;
	private static final float INNER = PANEL_W - PAD * 2F;
	private static final float HEADER_H = IslandDesign.BASE_H;
	private static final float GAP = IslandDesign.GAP;

	private static final int GRID_COLS = 2;
	private static final float TILE_W = (INNER - GAP) / GRID_COLS;
	private static final float TILE_H = 46F;
	private static final float STEP_Y = TILE_H + GAP;
	private static final float TILE_R = 10F;
	private static final float GRID_TOP = HEADER_H + GAP;
	private static final float VIEW_H = 2F * TILE_H + GAP;
	private static final float GRID_FADE = 24F;
	private static final float WALLPAPER_H = GRID_TOP + VIEW_H + PAD;

	private static final float SLIDER1_Y = HEADER_H + 13F;
	private static final float SLIDER_H = IslandDesign.BASE_H;
	private static final float SLIDER2_Y = SLIDER1_Y + SLIDER_H + GAP;
	private static final float SLIDER_TRACK_X = PAD * 2F;
	private static final float SLIDER_TRACK_W = INNER - PAD * 2F;

	private static final float HEADER_BTN_W = 50F;
	private static final float HEADER_BTN_H = 24F;
	private static final float HEADER_BTN_X = PANEL_W - PAD - HEADER_BTN_W;
	private static final float HEADER_BTN_Y = 8F;

	private static final int HOVER_SCROLL = -12;
	private static final int HOVER_EFFECTS_BTN = 300;
	private static final int HOVER_WALLPAPER_BTN = 301;

	// v10 card morph: 240/18 grows the shell out of the wallpaper button with the island bounce.
	// Opening keeps the island's 240/18 grow-out-of-button bounce.
	private final IslandDesign.Spring openSpring = new IslandDesign.Spring(240F, 20F, 0.004F, 0.02F);
	// Closing uses a softer spring that slightly passes the closed size and settles back (gentle squeeze rebound).
	private final IslandDesign.Spring retractSpring = new IslandDesign.Spring(280F, 24F, 0.004F, 0.02F, false);
	// Card swap: outgoing content fades out, incoming content fades in with a small directional nudge.
	private final IslandDesign.Spring viewSpring = new IslandDesign.Spring(240F, 20F, 0.004F, 0.02F);
	// Content blooms once the shell is nearly full size (island presence spring).
	private final IslandDesign.Spring presenceSpring = new IslandDesign.Spring(180F, 22F, 0.003F, 0.02F);

	private boolean initialized, closing;
	private int gridFadeTex = 0, gridFadeW = 0, gridFadeH = 0;
	private ByteBuffer gridFadeBuf;
	private int view = VIEW_WALLPAPER;

	private final SpringAnim iconHover = new SpringAnim();
	private final Map<Integer, SpringAnim> itemHovers = new HashMap<Integer, SpringAnim>();
	private final Scroll scroll = new Scroll();
	private int draggingSlider = 0;
	private long animLastNanos;
	private float frameDt = 0.016F;

	public BackgroundScene(GuiSoarMainMenu parent) {
		super(parent);
	}

	@Override
	public void initScene() {
		resetState();
	}

	private void resetState() {
		initialized = false;
		closing = false;
		view = VIEW_WALLPAPER;
		openSpring.snapTo(0F);
		retractSpring.snapTo(0F);
		viewSpring.snapTo(0F);
		presenceSpring.snapTo(0F);
		animLastNanos = 0L;
		draggingSlider = 0;
		scroll.resetAll();
		itemHovers.clear();
		iconHover.snapTo(0F);
	}

	/** Grows out of the real wallpaper button; reopening while closing resumes the live springs. */
	public void openOverlayAt(float screenX, float screenY) {
		if(closing) {
			// Reopening while the retract spring is still playing: hand its live position and
			// velocity back to the opening spring so the card continues from where it is.
			closing = false;
			openSpring.value = retractSpring.value;
			openSpring.velocity = retractSpring.velocity;
			openSpring.target = 1F;
			retractSpring.snapTo(0F);
			return;
		}
		if(initialized) return;
		initialized = true;
		view = VIEW_WALLPAPER;
		openSpring.snapTo(0F);
		retractSpring.snapTo(0F);
		viewSpring.snapTo(0F);
		presenceSpring.snapTo(0F);
		animLastNanos = 0L;
		draggingSlider = 0;
		scroll.resetAll();
		itemHovers.clear();
		iconHover.snapTo(0F);
	}

	@Override
	public void onSceneClosed() {
		resetState();
	}

	public void closeOverlay() {
		if(closing) return;
		closing = true;
		draggingSlider = 0;
		// Start the softer retract spring from the live opening state so an early close stays continuous.
		retractSpring.value = openSpring.value;
		retractSpring.velocity = openSpring.velocity;
		retractSpring.target = 0F;
	}

	private float activeProgress() {
		return closing ? retractSpring.value : openSpring.value;
	}

	private void finishClose() {
		closing = false;
		view = VIEW_WALLPAPER;
		openSpring.snapTo(0F);
		retractSpring.snapTo(0F);
		viewSpring.snapTo(0F);
		presenceSpring.snapTo(0F);
		GuiSoarMainMenu menu = getParent();
		if(menu.getCurrentScene() == this) {
			setCurrentScene(getSceneByClass(MainMenuScene.class));
		}else {
			menu.closeOverlay(this);
		}
	}

	private void setView(int next) {
		if(view == next || closing) return;
		view = next;
		viewSpring.target = (float) next;
		draggingSlider = 0;
	}

	private float menuK(ScaledResolution sr) {
		// Proportional to the window on both axes (no 0.82 floor) so the card shrinks with the window.
		return Math.max(0.25F, Math.min(1.08F, Math.min(sr.getScaledWidth() / 960F, sr.getScaledHeight() / 540F)));
	}

	private float topY(ScaledResolution sr) {
		return 10F * menuK(sr);
	}

	private float buttonSize(ScaledResolution sr) {
		return getParent().topButtonSize(sr);
	}

	private float originalButtonX(ScaledResolution sr) {
		return getParent().wallpaperButtonX(sr);
	}

	private float closeRight(ScaledResolution sr) {
		// Right edge of the original close button; the grown card expands over that area.
		return originalButtonX(sr) + 4F * menuK(sr) + 2F * buttonSize(sr);
	}

	/** Vertical unfolding: a soft eased curve of the same spring progress, so the card never balloons vertically. */
	private float heightCurve(float e) {
		return IslandDesign.fit(e, 0.06F, 0.82F);
	}

	/** 0 = close button fully visible, 1 = fully covered by the grown card. */
	public float getCloseButtonOpacity() {
		if(!initialized) return 1F;
		return 1F - IslandDesign.fit(IslandDesign.clamp01(activeProgress()), 0.18F, 0.92F);
	}

	/** {left, top, width, height, buttonSize}. At rest it equals the wallpaper button rect exactly. */
	private float[] layout(ScaledResolution sr) {
		float k = menuK(sr);
		float top = topY(sr);
		float btn = buttonSize(sr);
		float right = closeRight(sr);
		float fullW = PANEL_W * k;
		float finalLeft = right - fullW;
		float startLeft = originalButtonX(sr);
		float raw = activeProgress();
		float ec = IslandDesign.clamp01(raw);
		// Negative progress is the close overshoot past the closed button: damp it to a gentle squeeze
		// (~91% width, ~94% height at peak) so the widget softly rebounds instead of snapping shut.
		float e = raw < 0F ? Math.max(-0.08F, raw * 0.6F) : Math.min(1.12F, raw);
		float hProgress = raw < 0F ? e : heightCurve(ec);
		float left = startLeft + (finalLeft - startLeft) * e;
		float width = btn + (fullW - btn) * e;
		float height = btn + (WALLPAPER_H * k - btn) * hProgress;
		return new float[] { left, top, Math.max(1F, width), Math.max(1F, height), btn };
	}

	private int rowCount(BackgroundManager manager) {
		return (manager.getBackgrounds().size() + GRID_COLS - 1) / GRID_COLS;
	}

	private float maxScroll(BackgroundManager manager) {
		float content = rowCount(manager) * STEP_Y - GAP;
		return Math.max(0F, content - VIEW_H);
	}

	private float sliderNormX(float localX) {
		return Math.max(0F, Math.min(1F, (localX - SLIDER_TRACK_X) / SLIDER_TRACK_W));
	}

	private boolean inSliderZone(int localX, int localY, int id) {
		float pillY = id == 1 ? SLIDER1_Y : SLIDER2_Y;
		return localX >= PAD && localX <= PANEL_W - PAD && localY >= pillY && localY <= pillY + SLIDER_H;
	}

	private boolean inHeaderAction(int localX, int localY) {
		return localX >= HEADER_BTN_X && localX <= HEADER_BTN_X + HEADER_BTN_W && localY >= HEADER_BTN_Y && localY <= HEADER_BTN_Y + HEADER_BTN_H;
	}

	private void updateSliderDrag(float localMouseX, BackgroundManager manager) {
		if(draggingSlider == 0) return;
		if(!Mouse.isButtonDown(0)) {
			draggingSlider = 0;
			manager.save();
			return;
		}
		if(view != VIEW_EFFECTS) return;
		float norm = sliderNormX(localMouseX);
		if(draggingSlider == 1) manager.setOverlayOpacity(norm * BackgroundManager.getMaxOverlay());
		else if(draggingSlider == 2) manager.setBlurRadius(norm * BackgroundManager.getMaxBlur());
	}

	private SpringAnim hover(int key) {
		return itemHovers.computeIfAbsent(key, k -> new SpringAnim());
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks) {
		if(!initialized) return;
		ScaledResolution sr = new ScaledResolution(mc);
		Soar instance = Soar.getInstance();
		NanoVGManager nvg = instance.getNanoVGManager();
		BackgroundManager backgroundManager = instance.getProfileManager().getBackgroundManager();

		long now = System.nanoTime();
		if(animLastNanos != 0L) {
			// Real elapsed time (no 0.001s floor): animation speed must not depend on frame rate.
			frameDt = Math.min(0.1F, Math.max(0.00001F, (now - animLastNanos) / 1000000000F));
		}
		animLastNanos = now;

		viewSpring.target = (float) view;
		presenceSpring.target = closing ? 0F : 1F;
		if(closing) {
			retractSpring.target = 0F;
			retractSpring.update(frameDt);
			if(retractSpring.settled()) {
				finishClose();
				return;
			}
		}else {
			openSpring.target = 1F;
			openSpring.update(frameDt);
		}
		viewSpring.update(frameDt);
		presenceSpring.update(frameDt);

		float[] r = layout(sr);
		float k = menuK(sr);
		int localMouseX = Math.round((mouseX - r[0]) / k);
		int localMouseY = Math.round((mouseY - r[1]) / k);
		if(closing) draggingSlider = 0;
		boolean viewSettled = Math.abs(viewSpring.value - (float) view) < 0.06F;
		updateSliderDrag(localMouseX, backgroundManager);

		scroll.setMaxScroll(maxScroll(backgroundManager));
		if(!closing && view == VIEW_WALLPAPER && viewSettled && openSpring.value > 0.90F) {
			// Wheel hits the visible grid viewport, not content shifted by the scroll offset.
			if(inGrid(localMouseX, localMouseY)) scroll.onScroll();
		}
		scroll.onAnimation();

		final int lmX = localMouseX, lmY = localMouseY;
		final float fl = r[0], ft = r[1], fw = r[2], fh = r[3], fb = r[4];
		// Pass 1: card shell, integrated disc and page chrome (wallpaper tiles and scrollbar are drawn in separate passes).
		nvg.setupAndDraw(() -> drawNanoVG(mouseX, mouseY, lmX, lmY, sr, instance, nvg, backgroundManager, fl, ft, fw, fh, fb));
		float raw = activeProgress();
		float ec = IslandDesign.clamp01(raw);
		float presence = IslandDesign.clamp01(presenceSpring.value);
		float q = heightCurve(ec);
		float contentA = raw > 0.004F ? presence * IslandDesign.fit(ec, 0.84F, 0.985F) * IslandDesign.fit(q, 0.85F, 0.985F) : 0F;
		float pv = IslandDesign.clamp01(viewSpring.value);
		float tSwap = view == VIEW_EFFECTS ? pv : 1F - pv;
		float dir = view == VIEW_EFFECTS ? 1F : -1F;
		float outA = 1F - IslandDesign.fit(tSwap, 0F, 0.40F);
		float inA = IslandDesign.fit(tSwap, 0.56F, 0.96F);
		float outDx = -dir * 7F * IslandDesign.fit(tSwap, 0F, 0.40F);
		float inDx = dir * 9F * (1F - IslandDesign.fit(tSwap, 0.56F, 0.96F));
		float wpA = 0F, wpDx = 0F;
		boolean wpInteractive = false;
		if(contentA > 0.012F) {
			if(view == VIEW_EFFECTS) {
				if(outA > 0.012F) { wpA = contentA * outA; wpDx = outDx; }
			} else if(inA > 0.012F) {
				wpA = contentA * inA; wpDx = inDx;
				wpInteractive = !closing && raw > 0.94F && Math.abs(viewSpring.value - (float) view) < 0.06F;
			}
		}
		if(wpA > 0.012F) {
			float settle = 1F - presence;
			float scrollOffset = scroll.getValue();
			float maxScroll = maxScroll(backgroundManager);
			float fadeH = Math.min(GRID_FADE, VIEW_H * 0.5F);
			final float fWpA = wpA, fWpDx = wpDx, fSettle = settle;
			final boolean fInteractive = wpInteractive;
			float[] gridRect = gridScreenRect(sr, fl, ft, k, settle, wpDx);
			captureGridSurface(gridRect);
			nvg.setupAndDraw(() -> drawWallpaperTilesPass(nvg, sr, backgroundManager, fl, ft, k, fw, fh, fSettle, fWpA, fWpDx, fInteractive, lmX, lmY));
			float topFade = maxScroll > 0.5F ? IslandUi.clamp01(-scrollOffset / 6F) : 0F;
			float bottomFade = maxScroll > 0.5F ? IslandUi.clamp01((maxScroll + scrollOffset) / 6F) : 0F;
			drawGridFadeOverlay(gridRect, topFade, bottomFade, fadeH / VIEW_H);
			nvg.setupAndDraw(() -> drawWallpaperScrollbarPass(nvg, sr, backgroundManager, fl, ft, k, fw, fh, fSettle, fWpA, fWpDx, fInteractive, lmX, lmY));
		}
	}

	private void drawNanoVG(int screenMouseX, int screenMouseY, int mouseX, int mouseY, ScaledResolution sr, Soar instance,
			NanoVGManager nvg, BackgroundManager backgroundManager, float left, float top, float width, float height, float btn) {
		float k = menuK(sr);
		float raw = activeProgress();
		float ec = IslandDesign.clamp01(raw);
		float presence = IslandDesign.clamp01(presenceSpring.value);
		float q = heightCurve(ec);

		// ---- shell: starts as the exact wallpaper button rect and grows into the compact card ----
		float fullRadius = Math.min(IslandDesign.RADIUS * k, Math.min(width, height) * 0.5F);
		float compactRadius = Math.min(IslandDesign.RADIUS, btn * 0.5F);
		float radius = compactRadius + (fullRadius - compactRadius) * IslandDesign.fit(ec, 0F, 0.80F);
		radius = Math.max(0F, Math.min(radius, Math.min(width, height) * 0.5F));
		IslandDesign.capsuleBg(nvg, left, top, width, height, radius, 1F);

		// ---- integrated CD widget: the wallpaper button's image disc itself, gliding into the header ----
		float compactDisc = Math.min(IslandDesign.DISC_D, btn - 4F);
		float fullDisc = IslandDesign.DISC_D * k;
		float discDia = compactDisc + (fullDisc - compactDisc) * IslandDesign.fit(ec, 0F, 0.55F);
		float startCenterX = originalButtonX(sr) + btn * 0.5F;
		float headerCenterX = left + (PAD + IslandDesign.DISC_D * 0.5F) * k;
		float iconCx;
		float iconCy;
		if(raw < 0F) {
			// Closed overshoot: keep the disc centred and scaled inside the squeezed button.
			iconCx = left + width * 0.5F;
			iconCy = top + height * 0.5F;
			discDia *= Math.max(0.2F, Math.min(1F, width / btn));
		}else {
			iconCx = startCenterX + (headerCenterX - startCenterX) * ec;
			iconCy = top + HEADER_H * k * 0.5F;
		}
		boolean iconHovered = !closing && raw > 0.94F
				&& Math.abs(viewSpring.value - (float) view) < 0.06F
				&& MouseUtils.isInside(mouseX, mouseY, (int) PAD, 8, 24, 24);
		iconHover.update(iconHovered ? 1F : 0F, 200F, 21F, frameDt);
		IslandDesign.iconDisc(nvg, iconCx, iconCy, discDia, MaterialIcons.IMAGE, Fonts.MATERIAL, IslandUi.clamp01(iconHover.value) * 0.4F, 1F);

		if(raw <= 0.004F || width <= 1F || height <= 1F) return;

		// ---- soft bloom: only after the growing card is essentially big enough to hold everything ----
		float sizeFit = IslandDesign.fit(ec, 0.84F, 0.985F) * IslandDesign.fit(q, 0.85F, 0.985F);
		float contentA = presence * sizeFit;
		if(contentA <= 0.012F) return;

		boolean interactive = !closing && raw > 0.94F && Math.abs(viewSpring.value - (float) view) < 0.06F;
		nvg.save();
		nvg.translate(left, top);
		nvg.scale(0F, 0F, k);
		float localW = width / k, localH = height / k;
		nvg.scissor(1F, 1F, Math.max(0.5F, Math.min(PANEL_W, localW) - 2F), Math.max(0.5F, Math.min(WALLPAPER_H, localH) - 2F));

		float settle = 1F - presence;
		// Card swap: the old page fades out while drifting in the travel direction; the new page
		// fades in afterwards from the opposite side. The two alpha windows never overlap, so the
		// outgoing wallpaper can never poke out as a clipped half-page during the transition.
		float p = IslandDesign.clamp01(viewSpring.value);
		float t = view == VIEW_EFFECTS ? p : 1F - p;
		float dir = view == VIEW_EFFECTS ? 1F : -1F;
		float outAlphaF = 1F - IslandDesign.fit(t, 0F, 0.40F);
		float inAlphaF = IslandDesign.fit(t, 0.56F, 0.96F);
		float outDx = -dir * 7F * IslandDesign.fit(t, 0F, 0.40F);
		float inDx = dir * 9F * (1F - IslandDesign.fit(t, 0.56F, 0.96F));

		nvg.save();
		nvg.translate(0F, 2.4F * settle);
		nvg.scale(PANEL_W * 0.5F, WALLPAPER_H * 0.5F, 1F - 0.016F * settle);
		if(outAlphaF > 0.012F) {
			float oldA = contentA * outAlphaF;
			if(view == VIEW_EFFECTS) {
				drawWallpaperPage(nvg, backgroundManager, oldA, outDx, false,
						mouseX - Math.round(outDx), mouseY);
			}else {
				drawEffectsPage(nvg, backgroundManager, oldA, outDx, false,
						mouseX - Math.round(outDx), mouseY);
			}
		}
		if(inAlphaF > 0.012F) {
			float newA = contentA * inAlphaF;
			if(view == VIEW_EFFECTS) {
				drawEffectsPage(nvg, backgroundManager, newA, inDx, interactive,
						mouseX - Math.round(inDx), mouseY);
			}else {
				drawWallpaperPage(nvg, backgroundManager, newA, inDx, interactive,
						mouseX - Math.round(inDx), mouseY);
			}
		}
		nvg.restore();

		nvg.restore();
	}

	private void drawHeaderAction(NanoVGManager nvg, int hoverKey, int mouseX, int mouseY, boolean interactive, String glyph, String label) {
		boolean hovered = interactive && MouseUtils.isInside(mouseX, mouseY, (int) HEADER_BTN_X, (int) HEADER_BTN_Y,
				(int) Math.ceil(HEADER_BTN_W), (int) Math.ceil(HEADER_BTN_H));
		SpringAnim hsp = hover(hoverKey);
		hsp.update(hovered ? 1F : 0F, 200F, 21F, frameDt);
		float hov = IslandUi.clamp01(hsp.value);
		IslandDesign.capsule(nvg, HEADER_BTN_X, HEADER_BTN_Y, HEADER_BTN_W, HEADER_BTN_H, HEADER_BTN_H * 0.5F, hov, 1F);
		float font = 6.8F;
		float iconSize = 9.5F;
		float gap = 4F;
		float textW = nvg.getTextWidth(label, font, Fonts.DEMIBOLD);
		float contentW = iconSize + gap + textW;
		float startX = HEADER_BTN_X + (HEADER_BTN_W - contentW) * 0.5F;
		float cy = HEADER_BTN_Y + HEADER_BTN_H * 0.5F;
		nvg.drawCenteredTextMid(glyph, startX + iconSize * 0.5F, cy, IslandDesign.INK, iconSize, Fonts.MATERIAL);
		IslandUi.text(nvg, label, startX + iconSize + gap, cy, hovered ? IslandDesign.INK : IslandDesign.SUB, font, Fonts.DEMIBOLD);
	}

	private void drawWallpaperPage(NanoVGManager nvg, BackgroundManager backgroundManager, float alpha, float dx, boolean interactive, int mouseX, int mouseY) {
		nvg.save();
		nvg.pushAlpha(alpha);
		nvg.translate(dx, 0F);
		IslandUi.text(nvg, UiText.get("ui.bg.personalize", "个性化"), IslandDesign.TEXT_X, HEADER_H * 0.5F, IslandDesign.INK, 10.0F, Fonts.DEMIBOLD);
		drawHeaderAction(nvg, HOVER_EFFECTS_BTN, mouseX, mouseY, interactive, MaterialIcons.TUNE, UiText.get("ui.bg.effects", "效果"));
		// Tile hover springs advance once per frame here; the separate tile pass only reads their values.
		float scrollOffset = scroll.getValue();
		float gridMouseY = mouseY - scrollOffset;
		boolean mouseInGrid = interactive && inGrid(mouseX, mouseY);
		int idx = 0;
		for(Background bg : backgroundManager.getBackgrounds()) {
			float tx = PAD + (idx % GRID_COLS) * (TILE_W + GAP);
			float ty = GRID_TOP + (idx / GRID_COLS) * STEP_Y;
			boolean tileHover = mouseInGrid && MouseUtils.isInside(mouseX, Math.round(gridMouseY),
					(int) Math.floor(tx), (int) Math.floor(ty), (int) Math.ceil(TILE_W), (int) Math.ceil(TILE_H));
			hover(bg.getId()).update(tileHover ? 1F : 0F, 200F, 21F, frameDt);
			idx++;
		}
		nvg.popAlpha();
		nvg.restore();
	}

	/** Physical pixel rect {x, y, w, h} of the grid viewport in the current frame. */
	private float[] gridScreenRect(ScaledResolution sr, float left, float top, float k, float settle, float dx) {
		float sc = 1F - 0.016F * settle;
		float cx = PANEL_W * 0.5F, cy = WALLPAPER_H * 0.5F;
		float lx0 = PAD + dx, lx1 = PAD + INNER + dx;
		float ly0 = GRID_TOP, ly1 = GRID_TOP + VIEW_H;
		float x0 = left + (cx + (lx0 - cx) * sc) * k;
		float x1 = left + (cx + (lx1 - cx) * sc) * k;
		float y0 = top + (cy + (ly0 - cy) * sc + 2.4F * settle) * k;
		float y1 = top + (cy + (ly1 - cy) * sc + 2.4F * settle) * k;
		float pxX = mc.displayWidth / (float) sr.getScaledWidth();
		float pxY = mc.displayHeight / (float) sr.getScaledHeight();
		int rx0 = Math.max(0, (int) Math.floor(x0 * pxX));
		int ry0 = Math.max(0, (int) Math.floor(y0 * pxY));
		int rx1 = Math.min(mc.displayWidth, (int) Math.ceil(x1 * pxX));
		int ry1 = Math.min(mc.displayHeight, (int) Math.ceil(y1 * pxY));
		return new float[] { rx0, ry0, Math.max(0, rx1 - rx0), Math.max(0, ry1 - ry0) };
	}

	/** Captures the current frame (card surface without tiles) for the grid area. */
	private void captureGridSurface(float[] rect) {
		int w = (int) rect[2], h = (int) rect[3];
		if(w <= 0 || h <= 0) return;
		if(gridFadeTex == 0) {
			gridFadeTex = GL11.glGenTextures();
			gridFadeW = gridFadeH = 0;
		}
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, gridFadeTex);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, 33071);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, 33071);
		if(gridFadeW != w || gridFadeH != h) {
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
			gridFadeW = w;
			gridFadeH = h;
		}
		if(gridFadeBuf == null || gridFadeBuf.capacity() < w * h * 4) {
			gridFadeBuf = BufferUtils.createByteBuffer(w * h * 4);
		}
		try {
			mc.getFramebuffer().bindFramebuffer(false);
			int srcX = Math.max(0, Math.min(mc.displayWidth - w, (int) rect[0]));
			int srcY = Math.max(0, Math.min(mc.displayHeight - h, mc.displayHeight - ((int) rect[1] + h)));
			GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
			gridFadeBuf.clear();
			gridFadeBuf.limit(w * h * 4);
			GL11.glReadPixels(srcX, srcY, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, gridFadeBuf);
			gridFadeBuf.position(0);
			GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, gridFadeBuf);
		} catch(Throwable ignored) {}
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
	}

	/** Pass 2: wallpaper tiles only, full alpha inside the grid viewport (never updated hover springs here). */
	private void drawWallpaperTilesPass(NanoVGManager nvg, ScaledResolution sr, BackgroundManager backgroundManager,
			float left, float top, float k, float width, float height, float settle, float wpA, float wpDx,
			boolean interactive, int mouseX, int mouseY) {
		nvg.save();
		nvg.translate(left, top);
		nvg.scale(0F, 0F, k);
		float localW = width / k, localH = height / k;
		nvg.scissor(1F, 1F, Math.max(0.5F, Math.min(PANEL_W, localW) - 2F), Math.max(0.5F, Math.min(WALLPAPER_H, localH) - 2F));
		nvg.save();
		nvg.translate(0F, 2.4F * settle);
		nvg.scale(PANEL_W * 0.5F, WALLPAPER_H * 0.5F, 1F - 0.016F * settle);
		nvg.save();
		nvg.pushAlpha(wpA);
		nvg.translate(wpDx, 0F);
		nvg.intersectScissor(PAD, GRID_TOP, INNER, VIEW_H);
		float scrollOffset = scroll.getValue();
		boolean mouseInGrid = interactive && inGrid(mouseX, mouseY);
		float gridMouseY = mouseY - scrollOffset;
		java.util.List<Background> list = backgroundManager.getBackgrounds();
		int count = list.size();
		float[] lifts = new float[count];
		float[] hovs = new float[count];
		boolean[] selects = new boolean[count];
		boolean[] hovers = new boolean[count];
		for(int i = 0; i < count; i++) {
			Background bg = list.get(i);
			float tx = PAD + (i % GRID_COLS) * (TILE_W + GAP);
			float ty = GRID_TOP + (i / GRID_COLS) * STEP_Y;
			float sv = hover(bg.getId()).value;
			hovs[i] = IslandUi.clamp01(sv);
			lifts[i] = Math.max(0F, Math.min(1.6F, sv)) * 1.1F;
			hovers[i] = mouseInGrid && MouseUtils.isInside(mouseX, Math.round(gridMouseY),
					(int) Math.floor(tx), (int) Math.floor(ty), (int) Math.ceil(TILE_W), (int) Math.ceil(TILE_H));
			selects[i] = bg.equals(backgroundManager.getCurrentBackground()) && bg.getId() != 999;
		}
		drawWallpaperTiles(nvg, list, scrollOffset, lifts, hovs, selects, hovers, 1F, GRID_TOP - 1F, GRID_TOP + VIEW_H + 1F);
		nvg.popAlpha();
		nvg.restore();
		nvg.restore();
		nvg.restore();
	}

	/** Pass 3: scrollbar drawn on top of tiles. */
	private void drawWallpaperScrollbarPass(NanoVGManager nvg, ScaledResolution sr, BackgroundManager backgroundManager,
			float left, float top, float k, float width, float height, float settle, float wpA, float wpDx,
			boolean interactive, int mouseX, int mouseY) {
		float maxScroll = maxScroll(backgroundManager);
		if(maxScroll <= 0.5F) return;
		float scrollOffset = scroll.getValue();
		nvg.save();
		nvg.translate(left, top);
		nvg.scale(0F, 0F, k);
		float localW = width / k, localH = height / k;
		nvg.scissor(1F, 1F, Math.max(0.5F, Math.min(PANEL_W, localW) - 2F), Math.max(0.5F, Math.min(WALLPAPER_H, localH) - 2F));
		nvg.save();
		nvg.translate(0F, 2.4F * settle);
		nvg.scale(PANEL_W * 0.5F, WALLPAPER_H * 0.5F, 1F - 0.016F * settle);
		nvg.save();
		nvg.pushAlpha(wpA);
		nvg.translate(wpDx, 0F);
		float trackX = PANEL_W - PAD - 2F;
		float trackY = GRID_TOP + 2F;
		float trackH = VIEW_H - 4F;
		float thumbH = Math.max(16F, trackH * Math.min(1F, VIEW_H / (VIEW_H + maxScroll)));
		float thumbY = trackY + (trackH - thumbH) * IslandUi.clamp01(-scrollOffset / maxScroll);
		SpringAnim scrollSp = hover(HOVER_SCROLL);
		scrollSp.update(interactive && inGrid(mouseX, mouseY) ? 1F : 0F, 200F, 21F, frameDt);
		float railHov = IslandUi.clamp01(scrollSp.value);
		nvg.drawRoundedRect(trackX, trackY, 2.2F, trackH, 1.1F, new Color(255, 255, 255, Math.round(16F + 10F * railHov)));
		nvg.drawRoundedRect(trackX, thumbY, 2.2F, thumbH, 1.1F, new Color(255, 255, 255, Math.round(120F + 60F * railHov)));
		nvg.popAlpha();
		nvg.restore();
		nvg.restore();
		nvg.restore();
	}

	private static float smoothStep01(float x) {
		x = x < 0F ? 0F : (x > 1F ? 1F : x);
		return x * x * (3F - 2F * x);
	}

	/** GL pass: blends the captured card surface over the tiles with a continuous per-pixel vertical alpha ramp. */
	private void drawGridFadeOverlay(float[] rect, float topFade, float bottomFade, float fadeFrac) {
		if(gridFadeTex == 0 || rect == null) return;
		if(topFade <= 0.0005F && bottomFade <= 0.0005F) return;
		int rx = (int) rect[0], ry = (int) rect[1], rw = (int) rect[2], rh = (int) rect[3];
		if(rw <= 0 || rh <= 0) return;
		float fadePx = rh * fadeFrac;
		if(fadePx <= 0.5F) return;
		int dw = mc.displayWidth, dh = mc.displayHeight;
		GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
		GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadIdentity();
		GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadIdentity();
		try {
			GL11.glDisable(GL11.GL_DEPTH_TEST);
			GL11.glDisable(GL11.GL_CULL_FACE);
			GL11.glDisable(GL11.GL_ALPHA_TEST);
			GL11.glDisable(GL11.GL_LIGHTING);
			GL11.glDisable(GL11.GL_SCISSOR_TEST);
			GL11.glColorMask(true, true, true, true);
			GL11.glEnable(GL11.GL_TEXTURE_2D);
			GL11.glEnable(GL11.GL_BLEND);
			GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
			GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, gridFadeTex);
			if(topFade > 0.0005F) drawVerticalFadeQuad(rx, ry, rw, rh, fadePx, topFade, true, dw, dh);
			if(bottomFade > 0.0005F) drawVerticalFadeQuad(rx, ry, rw, rh, fadePx, bottomFade, false, dw, dh);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
		} finally {
			GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
			GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
			GL11.glPopAttrib();
		}
	}

	private void drawVerticalFadeQuad(int rx, int ry, int rw, int rh, float fadePx, float amount, boolean top, int dw, int dh) {
		int segs = 10;
		float yOuter = top ? ry : ry + rh;
		float dir = top ? 1F : -1F;
		for(int s = 0; s < segs; s++) {
			float d0 = s / (float) segs;
			float d1 = (s + 1) / (float) segs;
			float a0 = amount * (1F - smoothStep01(d0));
			float a1 = amount * (1F - smoothStep01(d1));
			float y0 = yOuter + dir * fadePx * d0;
			float y1 = yOuter + dir * fadePx * d1;
			float v0 = 1F - (y0 - ry) / rh;
			float v1 = 1F - (y1 - ry) / rh;
			float ny0 = 1F - 2F * y0 / dh;
			float ny1 = 1F - 2F * y1 / dh;
			float nx0 = 2F * rx / dw - 1F;
			float nx1 = 2F * (rx + rw) / dw - 1F;
			GL11.glBegin(GL11.GL_QUADS);
			GL11.glColor4f(1F, 1F, 1F, a0);
			GL11.glTexCoord2f(0F, v0); GL11.glVertex2f(nx0, ny0);
			GL11.glTexCoord2f(1F, v0); GL11.glVertex2f(nx1, ny0);
			GL11.glColor4f(1F, 1F, 1F, a1);
			GL11.glTexCoord2f(1F, v1); GL11.glVertex2f(nx1, ny1);
			GL11.glTexCoord2f(0F, v1); GL11.glVertex2f(nx0, ny1);
			GL11.glEnd();
		}
	}

	private void drawWallpaperTiles(NanoVGManager nvg, java.util.List<Background> list, float scrollOffset,
			float[] lifts, float[] hovs, boolean[] selects, boolean[] hovers,
			float alphaMul, float clipTop, float clipBottom) {
		for(int i = 0; i < list.size(); i++) {
			Background bg = list.get(i);
			float tx = PAD + (i % GRID_COLS) * (TILE_W + GAP);
			float ty = GRID_TOP + (i / GRID_COLS) * STEP_Y;
			float drawY = ty - lifts[i] + scrollOffset;
			if(drawY + TILE_H < clipTop - 0.5F || drawY > clipBottom + 0.5F) continue;
			float hov = hovs[i];
			boolean tileHover = hovers[i];
			boolean selected = selects[i];
			boolean addTile = bg.getId() == 999;
			nvg.save();
			nvg.pushAlpha(alphaMul);
			if(addTile) {
				IslandDesign.softCapsule(nvg, tx, drawY, TILE_W, TILE_H, TILE_R, hov, 1F, 1F);
				IslandDesign.iconDisc(nvg, tx + TILE_W * 0.5F, drawY + TILE_H * 0.5F, IslandDesign.DISC_D, MaterialIcons.ADD, Fonts.MATERIAL, 0.24F + 0.16F * hov, 1F);
			}else {
				if(bg instanceof DefaultBackground) {
					nvg.drawImageCover(((DefaultBackground) bg).getImage(), tx, drawY, TILE_W, TILE_H, TILE_R);
				}else {
					nvg.drawImageCover(((CustomBackground) bg).getImage(), tx, drawY, TILE_W, TILE_H, TILE_R);
				}
				if(tileHover && !selected) {
					nvg.drawRoundedRect(tx, drawY, TILE_W, TILE_H, TILE_R, new Color(255, 255, 255, Math.round(12F + 8F * hov)));
				}
				if(selected) {
					nvg.drawRoundedRect(tx, drawY, TILE_W, TILE_H, TILE_R, new Color(255, 255, 255, 26));
				}
				// 自带壁纸和自定义壁纸都能删，所以删除角标不再只挂给 CustomBackground。
				boolean removeHover = tileHover;
				if(selected && !removeHover) {
					IslandDesign.iconDisc(nvg, tx + TILE_W - 11F, drawY + 11F, 18F, MaterialIcons.CHECK, Fonts.MATERIAL, 0.30F, 1F);
				}else if(removeHover) {
					IslandDesign.iconDisc(nvg, tx + TILE_W - 11F, drawY + 11F, 18F, MaterialIcons.DELETE, Fonts.MATERIAL, 0.10F, 1F);
				}
			}
			IslandDesign.capsuleBg(nvg, tx + 4F, drawY + TILE_H - 15F, TILE_W - 8F, 12F, 6F, 0.88F);
			String name = IslandUi.fit(nvg, bg.getName(), 5.8F, Fonts.MEDIUM, TILE_W - 14F);
			IslandUi.textCentered(nvg, name, tx + TILE_W * 0.5F, drawY + TILE_H - 9F, IslandDesign.INK, 5.8F, Fonts.MEDIUM);
			nvg.popAlpha();
			nvg.restore();
		}
	}


	private void drawEffectsPage(NanoVGManager nvg, BackgroundManager backgroundManager, float alpha, float dx, boolean interactive, int mouseX, int mouseY) {
		nvg.save();
		nvg.pushAlpha(alpha);
		nvg.translate(dx, 0F);

		IslandUi.text(nvg, UiText.get("ui.bg.effectsTitle", "背景效果"), IslandDesign.TEXT_X, HEADER_H * 0.5F, IslandDesign.INK, 10.0F, Fonts.DEMIBOLD);
		drawHeaderAction(nvg, HOVER_WALLPAPER_BTN, mouseX, mouseY, interactive, MaterialIcons.WALLPAPER, UiText.get("ui.bg.wallpaper", "壁纸"));

		drawSlider(nvg, 1, UiText.get("ui.bg.overlay", "背景遮罩"),
				Math.round(backgroundManager.getOverlayOpacity() * 100F) + "%",
				backgroundManager.getOverlayOpacity() / BackgroundManager.getMaxOverlay(), interactive, mouseX, mouseY);
		drawSlider(nvg, 2, UiText.get("ui.bg.blur", "模糊设置"),
				backgroundManager.getBlurRadius() <= 0.25F ? UiText.get("ui.bg.off", "关闭")
						: String.format(Locale.ROOT, "%.1f px", backgroundManager.getBlurRadius()),
				backgroundManager.getBlurRadius() / BackgroundManager.getMaxBlur(), interactive, mouseX, mouseY);

		nvg.popAlpha();
		nvg.restore();
	}

	private void drawSlider(NanoVGManager nvg, int id, String label, String value, float norm, boolean interactive, int mouseX, int mouseY) {
		float pillY = id == 1 ? SLIDER1_Y : SLIDER2_Y;
		boolean hovered = interactive && (draggingSlider == id || inSliderZone(mouseX, mouseY, id));
		SpringAnim hsp = hover(200 + id);
		hsp.update(hovered ? 1F : 0F, 200F, 21F, frameDt);
		float hov = IslandUi.clamp01(hsp.value);
		IslandDesign.capsule(nvg, PAD, pillY, INNER, SLIDER_H, IslandDesign.RADIUS, hov, 1F);
		IslandUi.text(nvg, label, SLIDER_TRACK_X, pillY + 11.2F, IslandDesign.INK, 7.2F, Fonts.DEMIBOLD);
		IslandUi.textRight(nvg, value, PANEL_W - SLIDER_TRACK_X, pillY + 11.2F, hovered ? IslandDesign.INK : IslandDesign.SUB, 6.6F, Fonts.MEDIUM);
		float trackY = pillY + 25.5F;
		float trackH = 4.5F + hov * 0.6F;
		nvg.drawRoundedRect(SLIDER_TRACK_X, trackY - trackH * 0.5F, SLIDER_TRACK_W, trackH, trackH * 0.5F, new Color(255, 255, 255, Math.round(42F + 16F * hov)));
		float fillW = Math.max(0F, Math.min(SLIDER_TRACK_W, SLIDER_TRACK_W * IslandUi.clamp01(norm)));
		if(fillW > 0.5F) {
			nvg.drawRoundedRect(SLIDER_TRACK_X, trackY - trackH * 0.5F, fillW, trackH, trackH * 0.5F, new Color(255, 255, 255, 205));
		}
		float knobR = 4.6F + hov * 0.7F;
		nvg.drawCircle(SLIDER_TRACK_X + fillW, trackY, knobR + 1.5F, new Color(0, 0, 0, 38));
		nvg.drawCircle(SLIDER_TRACK_X + fillW, trackY, knobR, Color.WHITE);
		nvg.drawCircle(SLIDER_TRACK_X + fillW, trackY, knobR * 0.4F, IslandDesign.FILL);
	}

	private boolean inGrid(int localX, float localY) {
		return localX >= PAD && localX <= PAD + INNER && localY >= GRID_TOP && localY <= GRID_TOP + VIEW_H;
	}

	public boolean containsScreenPoint(int mouseX, int mouseY) {
		if(!initialized) return false;
		ScaledResolution sr = new ScaledResolution(mc);
		float[] r = layout(sr);
		return r[2] > 1F && MouseUtils.isInside(mouseX, mouseY, (int) (r[0] - 4F), (int) (r[1] - 4F), (int) Math.ceil(r[2] + 8F), (int) Math.ceil(r[3] + 8F));
	}

	@Override
	public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
		if(!initialized || closing) return;
		ScaledResolution sr = new ScaledResolution(mc);
		Soar instance = Soar.getInstance();
		FileManager fileManager = instance.getFileManager();
		BackgroundManager backgroundManager = instance.getProfileManager().getBackgroundManager();
		float[] r = layout(sr);
		float left = r[0], top = r[1], width = r[2], height = r[3];
		if(mouseButton == 0 && !MouseUtils.isInside(mouseX, mouseY, (int) left, (int) top, (int) Math.ceil(width), (int) Math.ceil(height))) {
			closeOverlay();
			return;
		}
		if(mouseButton != 0) return;
		if(openSpring.value < 0.94F) return;
		if(Math.abs(viewSpring.value - (float) view) > 0.06F) return;

		float k = menuK(sr);
		int localX = Math.round((mouseX - left) / k);
		int localY = Math.round((mouseY - top) / k);

		// The integrated image widget in the header is part of the card and also puts it away.
		if(MouseUtils.isInside(localX, localY, (int) PAD, 8, 24, 24)) {
			closeOverlay();
			return;
		}
		// The header pill switches between the separate wallpaper card and effects card.
		if(inHeaderAction(localX, localY)) {
			setView(view == VIEW_WALLPAPER ? VIEW_EFFECTS : VIEW_WALLPAPER);
			return;
		}

		if(view == VIEW_EFFECTS) {
			if(inSliderZone(localX, localY, 1)) {
				draggingSlider = 1;
				backgroundManager.setOverlayOpacity(sliderNormX(localX) * BackgroundManager.getMaxOverlay());
				backgroundManager.save();
				return;
			}
			if(inSliderZone(localX, localY, 2)) {
				draggingSlider = 2;
				backgroundManager.setBlurRadius(sliderNormX(localX) * BackgroundManager.getMaxBlur());
				backgroundManager.save();
				return;
			}
			return;
		}

		// Hit-test the visible viewport first; then convert the pointer to scrolled content
		// coordinates to find the tile under it. Using content Y in inGrid() broke the bottom rows.
		if(!inGrid(localX, localY)) return;
		float gridMouseY = localY - scroll.getValue();
		int index = 0;
		for(Background bg : backgroundManager.getBackgrounds()) {
			float tx = PAD + (index % GRID_COLS) * (TILE_W + GAP);
			float ty = GRID_TOP + (index / GRID_COLS) * STEP_Y;
			// Delete only on the badge circle itself so clicking the tile body always selects.
			float badgeCx = tx + TILE_W - 11F, badgeCy = ty + 11F;
			float badgeDx = localX - badgeCx, badgeDy = gridMouseY - badgeCy;
			if(bg.getId() != 999 && badgeDx * badgeDx + badgeDy * badgeDy <= 11F * 11F) {
				if(bg instanceof CustomBackground) {
					if(instance.getApi().isSpecialUser()) {
						backgroundManager.removeCustomBackground((CustomBackground) bg);
						instance.getProfileManager().save();
					}else {
						instance.getNotificationManager().post(me.eldodebug.soar.management.language.TranslateText.ERROR,
								me.eldodebug.soar.management.language.TranslateText.PREMIUM_ONLY, NotificationType.ERROR);
					}
				}else if(bg instanceof DefaultBackground) {
					backgroundManager.removeDefaultBackground((DefaultBackground) bg);
					instance.getProfileManager().save();
				}
				return;
			}
			if(MouseUtils.isInside(localX, Math.round(gridMouseY), (int) Math.floor(tx), (int) Math.floor(ty), (int) Math.ceil(TILE_W), (int) Math.ceil(TILE_H))) {
				if(bg.getId() == 999) {
					if(instance.getApi().isSpecialUser()) {
						Multithreading.runAsync(() -> {
							File file = FileUtils.selectImageFile(true);
							if(file == null) return;
							File bgCacheDir = new File(fileManager.getCacheDir(), "background");
							try {
								if(!bgCacheDir.exists() || !file.isFile() || !FileUtils.isImageFile(file.getName().toLowerCase(Locale.ROOT))) {
									instance.getNotificationManager().post(TranslateText.ERROR, TranslateText.BG_INVALID_IMAGE, NotificationType.ERROR);
									return;
								}
								BufferedImage img = ImageIO.read(file);
								if(img == null) {
									instance.getNotificationManager().post(TranslateText.ERROR, TranslateText.BG_INVALID_IMAGE, NotificationType.ERROR);
									return;
								}
								int iw = img.getWidth(), ih = img.getHeight();
								img.flush();
								String rawName = file.getName();
								int dot = rawName.lastIndexOf('.');
								String baseName = dot > 0 ? rawName.substring(0, dot) : rawName;
								String ext = FileUtils.getExtension(file).toLowerCase(Locale.ROOT);
								File destFile = new File(bgCacheDir, baseName + "." + ext);
								FileUtils.copyFile(file, destFile);
								backgroundManager.addCustomBackground(destFile);
								instance.getProfileManager().save();
								if(iw < 640 || ih < 360) {
									instance.getNotificationManager().post(TranslateText.IMAGE, TranslateText.BG_LOW_RES, NotificationType.WARNING);
								}
							} catch(IOException e) {
								instance.getNotificationManager().post(TranslateText.ERROR, TranslateText.BG_INVALID_IMAGE, NotificationType.ERROR);
							}
						});
					}else {
						instance.getNotificationManager().post(me.eldodebug.soar.management.language.TranslateText.ERROR,
								me.eldodebug.soar.management.language.TranslateText.PREMIUM_ONLY, NotificationType.ERROR);
					}
				}else {
					if(bg instanceof CustomBackground && !instance.getApi().isSpecialUser()) {
						instance.getNotificationManager().post(me.eldodebug.soar.management.language.TranslateText.ERROR,
								me.eldodebug.soar.management.language.TranslateText.PREMIUM_ONLY, NotificationType.ERROR);
						return;
					}
					backgroundManager.setCurrentBackground(bg);
					instance.getProfileManager().save();
				}
				return;
			}
			index++;
		}
	}

	@Override
	public void mouseReleased(int mouseX, int mouseY, int mouseButton) {
		if(draggingSlider != 0) {
			draggingSlider = 0;
			Soar.getInstance().getProfileManager().getBackgroundManager().save();
		}
	}

	@Override
	public void keyTyped(char typedChar, int keyCode) {
		if(keyCode == Keyboard.KEY_ESCAPE && !closing) {
			closeOverlay();
		}
	}
}