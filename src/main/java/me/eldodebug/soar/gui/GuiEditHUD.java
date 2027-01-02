package me.eldodebug.soar.gui;

import java.awt.Color;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.modmenu.ModMenuTheme;
import me.eldodebug.soar.integration.dango.DangoBridge;
import me.eldodebug.soar.management.color.palette.ColorPalette;
import me.eldodebug.soar.management.color.palette.ColorType;
import me.eldodebug.soar.management.event.impl.EventRender2D;
import me.eldodebug.soar.management.event.impl.EventRenderNotification;
import me.eldodebug.soar.management.mods.HUDMod;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.MaterialIcons;
import me.eldodebug.soar.utils.MathUtils;
import me.eldodebug.soar.utils.animation.normal.Animation;
import me.eldodebug.soar.utils.animation.normal.Direction;
import me.eldodebug.soar.utils.animation.normal.easing.EaseBackIn;
import me.eldodebug.soar.utils.animation.simple.SimpleAnimation;
import me.eldodebug.soar.utils.mouse.MouseUtils;
import me.eldodebug.soar.utils.mouse.Scroll;
import me.eldodebug.soar.utils.render.BlurUtils;
import me.eldodebug.soar.utils.render.blur.HudBackdropBlur;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;

public class GuiEditHUD extends GuiScreen {

	// 就地初始化，不能只在 initGui() 里 new：外部注入的客户端可能直接换掉 currentScreen
	// 而不经过 initGui，此时第一次 drawScreen 读到 null，getValue() 直接空指针崩端。
	private Animation introAnimation = new EaseBackIn(320, 1.0F, 2.0F);
	private final boolean fromModMenu;
	private boolean snapping, canSnap;
	private final ArrayList<HUDMod> mods;
	private final HashMap<HUDMod, SimpleAnimation> labelAnimations = new HashMap<HUDMod, SimpleAnimation>();

	private static final float LAYER_ROW_H = 20F;
	private static final float HANDLE_W = 5F, HANDLE_H = 42F, HANDLE_HOVER_W = 11F, HANDLE_HOVER_H = 58F;
	private static final float HANDLE_HIT_W = 14F, HANDLE_HIT_H = 68F;
	private static final float PANEL_W = 150F, PANEL_H = 350F;
	private final Scroll layerScroll = new Scroll();
	private final ArrayList<LayerRow> layerRows = new ArrayList<LayerRow>();
	private final HashMap<String, SimpleAnimation> layerRowAnims = new HashMap<String, SimpleAnimation>();
	private final SimpleAnimation layerHoverAnim = new SimpleAnimation(0.0F);
	private float layerRevealValue, layerAnimFrom;
	private long layerAnimStart = System.currentTimeMillis();
	private int layerRevealTarget;
	private boolean layerPanelOpen;
	private float layerPanelX, layerPanelY, layerPanelW, layerPanelH, layerListTop, layerListHeight;
	private float layerHandleX, layerHandleY;
	private boolean mouseInLayerPanel, mouseInLayerEdge;
	private int lastMouseX, lastMouseY;

	public GuiEditHUD(boolean fromModMenu) {
		this.fromModMenu = fromModMenu;
		this.mods = Soar.getInstance().getModManager().getHudMods();
		Collections.reverse(mods);
	}

	@Override
	public void initGui() {
		for(HUDMod m : mods) {
			m.setDragging(false);
			m.getAnimation().setValue(0.0F);
			SimpleAnimation la = labelAnimations.get(m);
			if(la != null) la.setValue(0.0F);
		}
		layerPanelOpen = false;
		layerHoverAnim.setValue(0.0F);
		layerRevealValue = 0F;
		layerAnimFrom = 0F;
		layerRevealTarget = 0;
		layerAnimStart = System.currentTimeMillis();
		layerRowAnims.clear();
		introAnimation = new EaseBackIn(320, 1.0F, 2.0F);
		introAnimation.setDirection(Direction.FORWARDS);
	}

	private boolean isOverLayerHandle(ScaledResolution sr, int mouseX, int mouseY) {
		float srW = sr.getScaledWidth(), srH = sr.getScaledHeight();
		return MouseUtils.isInside(mouseX, mouseY, srW - HANDLE_HIT_W, srH / 2F - HANDLE_HIT_H / 2F, HANDLE_HIT_W, HANDLE_HIT_H);
	}

	private boolean isInsideLayerPanel(ScaledResolution sr, int mouseX, int mouseY) {
		float srW = sr.getScaledWidth(), srH = sr.getScaledHeight();
		float targetH = Math.min(PANEL_H, srH - 20F);
		float fullX = srW - PANEL_W - 6F;
		float fullY = srH / 2F - targetH / 2F;
		return MouseUtils.isInside(mouseX, mouseY, fullX, fullY, PANEL_W + 6F, targetH);
	}

	private void updateLayerState(ScaledResolution sr, int mouseX, int mouseY, Soar instance) {
		float srW = sr.getScaledWidth(), srH = sr.getScaledHeight();
		float targetH = Math.min(PANEL_H, srH - 20F);
		long now = System.currentTimeMillis();
		boolean overEdge = isOverLayerHandle(sr, mouseX, mouseY);
		// 悬停只做平滑的放大提示，不再自动展开；点击入口才打开，点击面板外的空白处才关闭。
		layerHoverAnim.setAnimation((!layerPanelOpen && overEdge) ? 1.0F : 0.0F, 10);
		float hover = Math.max(0.0F, Math.min(1.0F, layerHoverAnim.getValue()));
		float handleW = HANDLE_W + (HANDLE_HOVER_W - HANDLE_W) * hover;
		float handleH = HANDLE_H + (HANDLE_HOVER_H - HANDLE_H) * hover;
		layerHandleX = srW - handleW;
		layerHandleY = srH / 2F - handleH / 2F;
		int target = layerPanelOpen ? 1 : 0;
		if(target != layerRevealTarget) {
			layerRevealTarget = target;
			layerAnimFrom = layerRevealValue;
			layerAnimStart = now;
		}
		float tp = Math.min(1.0F, (now - layerAnimStart) / 360.0F);
		float eased = 1.0F - (1.0F - tp) * (1.0F - tp) * (1.0F - tp);
		layerRevealValue = layerAnimFrom + (target - layerAnimFrom) * eased;
		if(tp >= 1.0F) layerRevealValue = target;
		float e = Math.max(0.0F, Math.min(1.0F, layerRevealValue));
		layerPanelW = handleW + (PANEL_W - handleW) * e;
		layerPanelH = handleH + (targetH - handleH) * e;
		layerPanelX = srW - layerPanelW - 6.0F * e;
		layerPanelY = srH / 2.0F - layerPanelH / 2.0F;
		layerListTop = layerPanelY + 46.0F;
		layerListHeight = Math.max(10.0F, layerPanelH - 56.0F);
		mouseInLayerEdge = overEdge;
		mouseInLayerPanel = layerPanelOpen && MouseUtils.isInside(mouseX, mouseY, layerPanelX, layerPanelY, layerPanelW + 6.0F, layerPanelH + 4.0F);
		rebuildLayerRows(instance);
		layerScroll.setMaxScroll(Math.max(0F, layerRows.size() * LAYER_ROW_H - layerListHeight));
		if(mouseInLayerPanel && e > 0.7F) layerScroll.onScroll();
		layerScroll.onAnimation();
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks) {
		lastMouseX = mouseX; lastMouseY = mouseY;
		ScaledResolution sr = new ScaledResolution(mc);
		Soar instance = Soar.getInstance();
		NanoVGManager nvg = instance.getNanoVGManager();
		ColorPalette palette = instance.getColorManager().getPalette();
		snapping = false;
		if(introAnimation.isDone(Direction.BACKWARDS)) {
			mc.displayGuiScreen(null);
		}
		BlurUtils.drawBlurScreen((float) (Math.min(introAnimation.getValue(), 1) * 20) + 1F);
		updateLayerState(sr, mouseX, mouseY, instance);

		// 第一遍只画定位网格，并更新 HUD 的拖动/缩放/吸附；编辑器叠加层留到 HUD 全部画完之后再画。
		nvg.setupAndDraw(() -> {
			int halfScreenWidth = sr.getScaledWidth() / 2;
			int halfScreenHeight = sr.getScaledHeight() / 2;
			nvg.drawRect(0, halfScreenHeight, sr.getScaledWidth(), 0.5F, palette.getBackgroundColor(ColorType.DARK));
			nvg.drawRect(halfScreenWidth, 0, 0.5F, sr.getScaledHeight(), palette.getBackgroundColor(ColorType.DARK));
			for(HUDMod m : mods) {
				if(!m.isToggled() || m.isHide()) continue;
				HUDMod topMost = null;
				for(HUDMod m2 : mods) {
					if(m2.isToggled() && !m2.isHide() && MouseUtils.isInside(mouseX, mouseY, m2.getX(), m2.getY(), m2.getWidth(), m2.getHeight())) { topMost = m2; break; }
				}
				boolean isInside = topMost == m;
				if(isInside && !mouseInLayerPanel && !mouseInLayerEdge) {
					int dWheel = Mouse.getDWheel();
					if(dWheel != 0) {
						float newScale = m.getScale() + (dWheel > 0 ? 0.1F : -0.1F);
						m.setScale(Math.round(newScale * 10.0F) / 10.0F);
					}
				}
				m.getAnimation().setAnimation(isInside ? 1.0F : 0.0F, 14);
				if(m.isDragging()) { m.setX(mouseX + m.getDraggingX()); m.setY(mouseY + m.getDraggingY()); }
				int modX = m.getX(), modY = m.getY(), modWidth = m.getWidth(), modHeight = m.getHeight();
				int snapRange = 5;
				m.setX(Math.max(0, Math.min(modX, sr.getScaledWidth() - modWidth)));
				m.setY(Math.max(0, Math.min(modY, sr.getScaledHeight() - modHeight)));
				if(canSnap) {
					if(MathUtils.isInRange(modX + modWidth / 2, halfScreenWidth - snapRange, halfScreenWidth + snapRange)) m.setX(halfScreenWidth - modWidth / 2);
					if(MathUtils.isInRange(modY + modHeight / 2, halfScreenHeight - snapRange, halfScreenHeight + snapRange)) m.setY(halfScreenHeight - modHeight / 2);
				}
				for(HUDMod m2 : instance.getModManager().getHudMods()) {
					if(!m2.isToggled() || !m.isDragging() || m2.equals(m) || snapping || !canSnap) continue;
					int mod2X = m2.getX(), mod2Y = m2.getY(), mod2Width = m2.getWidth(), mod2Height = m2.getHeight();
					if(MathUtils.isInRange(mod2X, modX - snapRange, modX + snapRange)) { nvg.drawRect(mod2X, 0, 0.5F, sr.getScaledHeight(), new Color(217, 60, 255)); snapping = true; m.setX(mod2X); }
					if(MathUtils.isInRange(mod2Y, modY - snapRange, modY + snapRange)) { nvg.drawRect(0, mod2Y, sr.getScaledWidth(), 0.5F, new Color(217, 60, 255)); snapping = true; m.setY(mod2Y); }
					if(MathUtils.isInRange(mod2X + mod2Width, modX - snapRange, modX + snapRange)) { nvg.drawRect(mod2X + mod2Width, 0, 0.5F, sr.getScaledHeight(), new Color(217, 60, 255)); snapping = true; m.setX(mod2X + mod2Width); }
					if(MathUtils.isInRange(mod2Y + mod2Height, modY - snapRange, modY + snapRange)) { nvg.drawRect(0, mod2Y + mod2Height, sr.getScaledWidth(), 0.5F, new Color(217, 60, 255)); snapping = true; m.setY(mod2Y + mod2Height); }
					if(MathUtils.isInRange(mod2X, modX + modWidth - snapRange, modX + modWidth + snapRange)) { nvg.drawRect(mod2X, 0, 0.5F, sr.getScaledHeight(), new Color(217, 60, 255)); snapping = true; m.setX(mod2X - modWidth); }
					if(MathUtils.isInRange(mod2Y, modY + modHeight - snapRange, modY + modHeight + snapRange)) { nvg.drawRect(0, mod2Y, sr.getScaledWidth(), 0.5F, new Color(217, 60, 255)); snapping = true; m.setY(mod2Y - modHeight); }
					if(MathUtils.isInRange(mod2X + mod2Width, modX + modWidth - snapRange, modX + modWidth + snapRange)) { nvg.drawRect(mod2X + mod2Width, 0, 0.5F, sr.getScaledHeight(), new Color(217, 60, 255)); snapping = true; m.setX(mod2X + mod2Width - modWidth); }
					if(MathUtils.isInRange(mod2Y + mod2Height, modY + modHeight - snapRange, modY + modHeight + snapRange)) { nvg.drawRect(0, mod2Y + mod2Height, sr.getScaledWidth(), 0.5F, new Color(217, 60, 255)); snapping = true; m.setY(mod2Y + mod2Height - modHeight); }
				}
			}
		});

		HudBackdropBlur.prepare();
		new EventRender2D(partialTicks).call();

		// 第二遍：HUD 与歌词全部画完之后才画编辑器叠加层，保证名称/边框/层级侧栏永远在最上面。
		nvg.setupAndDraw(() -> drawEditorOverlay(nvg, sr, mouseX, mouseY, instance));
		new EventRenderNotification().call();
	}

	private void drawEditorOverlay(NanoVGManager nvg, ScaledResolution sr, int mouseX, int mouseY, Soar instance) {
		ColorPalette palette = instance.getColorManager().getPalette();
		for(HUDMod m : mods) {
			if(!m.isToggled() || m.isHide()) continue;
			// 选中框
			nvg.drawOutlineRoundedRect(m.getX() - 2, m.getY() - 2, m.getWidth() + 4, m.getHeight() + 4, 6.5F * m.getScale(), 2F,
					palette.getBackgroundColor(ColorType.DARK, (int) (m.getAnimation().getValue() * 255)));
			HUDMod topMost = null;
			for(HUDMod m2 : mods) {
				if(m2.isToggled() && !m2.isHide() && MouseUtils.isInside(mouseX, mouseY, m2.getX(), m2.getY(), m2.getWidth(), m2.getHeight())) { topMost = m2; break; }
			}
			boolean hoveringName = topMost == m;
			SimpleAnimation la = labelAnimations.get(m);
			if(la == null) { la = new SimpleAnimation(0.0F); labelAnimations.put(m, la); }
			la.setAnimation((hoveringName || m.isDragging()) ? 1.0F : 0.0F, 15);
			float p = Math.max(0.0F, Math.min(1.0F, la.getValue()));
			if(p > 0.01F) {
				String hudName = m.getName();
				float nameW = nvg.getTextWidth(hudName, 8.0F, Fonts.MEDIUM) + 12F;
				float labelH = 16.0F;
				float gap = 4.0F;
				boolean above = m.getY() - labelH - gap >= 2.0F;
				float endY = above ? (m.getY() - labelH - gap) : (m.getY() + m.getHeight() + gap);
				float startY = endY + (above ? 4.0F : -4.0F);
				float endX = Math.max(2.0F, Math.min(m.getX(), sr.getScaledWidth() - nameW - 2.0F));
				float lx = endX;
				float ly = startY + (endY - startY) * p;
				float sc = 0.82F + 0.18F * p;
				nvg.save();
				nvg.scale(lx + nameW / 2F, ly + labelH / 2F, sc);
				nvg.setAlpha(p);
				nvg.drawShadow(lx, ly, nameW, labelH, 6F, 8);
				nvg.drawRoundedRect(lx, ly, nameW, labelH, 6F, ModMenuTheme.surfaceContainerHigh());
				nvg.drawOutlineRoundedRect(lx, ly, nameW, labelH, 6F, 1F, ModMenuTheme.applyAlpha(ModMenuTheme.primary(), 110));
				nvg.drawCenteredTextMid(hudName, lx + nameW / 2F, ly + labelH / 2F, ModMenuTheme.onSurface(), 8.0F, Fonts.MEDIUM);
				nvg.restore();
			}
		}
		drawLayerSidebar(nvg, sr);
	}

	private void rebuildLayerRows(Soar instance) {
		layerRows.clear();
		for(HUDMod hm : instance.getModManager().getHudMods()) {
			if(hm.isToggled() && !hm.isHide()) {
				LayerRow row = new LayerRow();
				row.name = hm.getName();
				row.key = "mod:" + hm.getNameKey();
				row.mod = hm;
				row.cockpit = false;
				layerRows.add(row);
			}
		}
		if(DangoBridge.isAvailable()) {
			LayerRow row = new LayerRow();
			row.name = "驾驶舱歌词";
			row.key = "cockpit";
			row.cockpit = true;
			layerRows.add(row);
		}
		// 聊天栏：原版画在自定义 HUD 之前、总被挡住。加进层级列表后由绘制顺序统一调度，
		// 默认层级 100000 在所有 HUD 之上，可在这里往上/往下挪。
		{
			LayerRow row = new LayerRow();
			row.name = "聊天栏";
			row.key = "chat";
			row.chat = true;
			layerRows.add(row);
		}
		Collections.sort(layerRows, new Comparator<LayerRow>() {
			@Override
			public int compare(LayerRow a, LayerRow b) {
				return Integer.compare(b.layerValue(), a.layerValue());
			}
		});
	}

	private float layerRowSlot(int index, LayerRow row) {
		SimpleAnimation ra = layerRowAnims.get(row.key);
		if(ra == null) { ra = new SimpleAnimation(index); layerRowAnims.put(row.key, ra); }
		ra.setAnimation(index, 14);
		return ra.getValue();
	}

	private void drawLayerSidebar(NanoVGManager nvg, ScaledResolution sr) {
		float e = Math.max(0.0F, Math.min(1.0F, layerRevealValue));
		float srH = sr.getScaledHeight();
		if(e < 0.99F) {
			// 右侧细条：悬停时平滑变宽变高作为可点击提示，点击后才展开层级面板
			float hover = Math.max(0.0F, Math.min(1.0F, layerHoverAnim.getValue()));
			float hw = HANDLE_W + (HANDLE_HOVER_W - HANDLE_W) * hover;
			float hh = HANDLE_H + (HANDLE_HOVER_H - HANDLE_H) * hover;
			float barX = sr.getScaledWidth() - hw;
			float barY = srH / 2F - hh / 2F;
			nvg.save();
			nvg.setAlpha(1.0F - e);
			nvg.drawRoundedRect(barX, barY, hw, hh, hw / 2F, ModMenuTheme.applyAlpha(ModMenuTheme.surfaceContainerHigh(), 200));
			nvg.drawOutlineRoundedRect(barX, barY, hw, hh, hw / 2F, 0.8F, ModMenuTheme.applyAlpha(ModMenuTheme.primary(), (int) (55 + 90 * hover)));
			if(hover > 0.2F) {
				nvg.setAlpha((1.0F - e) * hover);
				nvg.drawCenteredTextMid(MaterialIcons.CHEVRON_LEFT, barX + hw / 2F, barY + hh / 2F, ModMenuTheme.primary(), 8.0F, Fonts.MATERIAL);
			}
			nvg.restore();
		}
		if(e <= 0.02F) return;
		nvg.save();
		nvg.setAlpha(Math.max(0.0F, Math.min(1.0F, (e - 0.05F) / 0.80F)));
		// 更细长、更轻的面板：浅阴影配半透明表面，降低存在感但保持文字可读。
		nvg.drawShadow(layerPanelX, layerPanelY, layerPanelW, layerPanelH, 12F, 5);
		nvg.drawRoundedRect(layerPanelX, layerPanelY, layerPanelW, layerPanelH, 12F, ModMenuTheme.applyAlpha(ModMenuTheme.surfaceContainer(), 228));
		nvg.drawOutlineRoundedRect(layerPanelX, layerPanelY, layerPanelW, layerPanelH, 12F, 0.8F, ModMenuTheme.applyAlpha(ModMenuTheme.outlineVariant(), 165));
		nvg.drawRoundedRect(layerPanelX + 12F, layerPanelY + 10F, 24F, 24F, 12F, ModMenuTheme.surfaceContainerLow());
		nvg.drawCenteredTextMid(MaterialIcons.TUNE, layerPanelX + 24F, layerPanelY + 22F, ModMenuTheme.primary(), 12F, Fonts.MATERIAL);
		nvg.drawText("HUD 层级", layerPanelX + 44F, layerPanelY + 10F, ModMenuTheme.onSurface(), 11.0F, Fonts.DEMIBOLD);
		nvg.drawText("点击空白处收起", layerPanelX + 44F, layerPanelY + 25F, ModMenuTheme.onSurfaceVariant(), 6.5F, Fonts.REGULAR);
		Color clear = ModMenuTheme.applyAlpha(ModMenuTheme.outlineVariant(), 0);
		nvg.drawHorizontalGradientRect(layerPanelX + 12F, layerPanelY + 38F, layerPanelW - 24F, 1F, clear, ModMenuTheme.outlineVariant());
		int visibleCount = Math.max(1, (int) (layerListHeight / LAYER_ROW_H));
		float scrollY = layerScroll.getValue();
		nvg.save();
		nvg.scissor(layerPanelX + 5F, layerListTop, layerPanelW - 10F, layerListHeight);
		for(int i = 0; i < layerRows.size(); i++) {
			LayerRow row = layerRows.get(i);
			float ry = layerListTop + layerRowSlot(i, row) * LAYER_ROW_H + scrollY;
			if(ry + LAYER_ROW_H < layerListTop || ry > layerListTop + layerListHeight) continue;
			boolean hover = MouseUtils.isInside(lastMouseX, lastMouseY, layerPanelX + 5F, ry, layerPanelW - 10F, LAYER_ROW_H);
			nvg.drawRoundedRect(layerPanelX + 7F, ry + 1F, layerPanelW - 14F, LAYER_ROW_H - 2F, 7F,
					hover ? ModMenuTheme.surfaceContainerHigh() : ModMenuTheme.applyAlpha(ModMenuTheme.surfaceContainerLow(), 190));
			nvg.drawText(nvg.getLimitText(row.name, 8.0F, Fonts.MEDIUM, layerPanelW - 62F), layerPanelX + 14F, ry + 5.5F, ModMenuTheme.onSurface(), 8.0F, Fonts.MEDIUM);
			float bx = layerPanelX + layerPanelW - 46F;
			float by = ry + 2F;
			nvg.drawRoundedRect(bx, by, 17F, 16F, 8F, ModMenuTheme.surfaceContainerHighest());
			nvg.drawCenteredTextMid(MaterialIcons.ARROW_UPWARD, bx + 8.5F, by + 8F, i > 0 ? ModMenuTheme.primary() : ModMenuTheme.applyAlpha(ModMenuTheme.onSurfaceVariant(), 70), 10F, Fonts.MATERIAL);
			nvg.drawRoundedRect(bx + 19F, by, 17F, 16F, 8F, ModMenuTheme.surfaceContainerHighest());
			nvg.drawCenteredTextMid(MaterialIcons.ARROW_DOWNWARD, bx + 27.5F, by + 8F, i < layerRows.size() - 1 ? ModMenuTheme.primary() : ModMenuTheme.applyAlpha(ModMenuTheme.onSurfaceVariant(), 70), 10F, Fonts.MATERIAL);
		}
		nvg.restore();
		nvg.restore();
	}

	private void swapLayerRows(int i, int j) {
		LayerRow a = layerRows.get(i);
		LayerRow b = layerRows.get(j);
		int av = a.layerValue();
		int bv = b.layerValue();
		if(av == bv) { av = bv + 2; bv = bv + 1; }
		a.setLayerValue(bv);
		b.setLayerValue(av);
	}

	@Override
	public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
		if(layerPanelOpen) {
			ScaledResolution sr = new ScaledResolution(mc);
			if(isInsideLayerPanel(sr, mouseX, mouseY)) {
				// 点击面板内部：只响应上下移动按钮，任何按键都不关闭面板，也不穿透去拖动下面的 HUD。
				if(mouseButton == 0 && layerRevealValue > 0.55F) {
					rebuildLayerRows(Soar.getInstance());
					float scrollY = layerScroll.getValue();
					for(int i = 0; i < layerRows.size(); i++) {
						LayerRow row = layerRows.get(i);
						float ry = layerListTop + layerRowSlot(i, row) * LAYER_ROW_H + scrollY;
						if(ry + LAYER_ROW_H < layerListTop || ry > layerListTop + layerListHeight) continue;
						float bx = layerPanelX + layerPanelW - 46F;
						float by = ry + 2F;
						int swapWith = -1;
						if(MouseUtils.isInside(mouseX, mouseY, bx, by, 17F, 16F) && i > 0) swapWith = i - 1;
						else if(MouseUtils.isInside(mouseX, mouseY, bx + 19F, by, 17F, 16F) && i < layerRows.size() - 1) swapWith = i + 1;
						if(swapWith >= 0) {
							swapLayerRows(i, swapWith);
							return;
						}
					}
				}
				return;
			}
			if(mouseButton == 0) {
				// 点击面板旁边的空白区域：只收起面板，不顺手拖动 HUD。
				layerPanelOpen = false;
				return;
			}
		}else if(mouseButton == 0 && isOverLayerHandle(new ScaledResolution(mc), mouseX, mouseY)) {
			// 只有明确点击右侧入口才展开层级面板。
			layerPanelOpen = true;
			return;
		}

		for(HUDMod m : mods) {
			if(!m.isToggled() || m.isHide()) continue;
			HUDMod topMost = null;
			for(HUDMod m2 : mods) {
				if(m2.isToggled() && !m2.isHide() && MouseUtils.isInside(mouseX, mouseY, m2.getX(), m2.getY(), m2.getWidth(), m2.getHeight())) { topMost = m2; break; }
			}
			boolean isInside = topMost == m;
			if(mouseButton == 0) canSnap = true;
			if(mouseButton == 1) canSnap = false;
			if(mouseButton == 2 && isInside) m.setScale(1.0F);
			if(isInside) {
				m.setDragging(true);
				m.setDraggingX(m.getX() - mouseX);
				m.setDraggingY(m.getY() - mouseY);
			}
		}
		try { super.mouseClicked(mouseX, mouseY, mouseButton); } catch(IOException e) { e.printStackTrace(); }
	}

	@Override
	public void mouseReleased(int mouseX, int mouseY, int mouseButton) {
		for(HUDMod m : mods) {
			m.setDragging(false);
			m.captureAnchor();
		}
		try { super.mouseClicked(mouseX, mouseY, mouseButton); } catch(IOException e) { e.printStackTrace(); }
	}

	@Override
	public void keyTyped(char typedChar, int keyCode) {
		if(keyCode == Keyboard.KEY_ESCAPE) {
			if(fromModMenu) mc.displayGuiScreen(Soar.getInstance().getApi().getModMenu());
			else introAnimation.setDirection(Direction.BACKWARDS);
		}
	}

	@Override
	public boolean doesGuiPauseGame() { return false; }

	private class LayerRow {
		private String name;
		private String key;
		private HUDMod mod;
		private boolean cockpit;
		private boolean chat;
		private int layerValue() { if(chat) return HUDMod.chatLayer; return cockpit ? DangoBridge.getCockpitLyricsLayer() : mod.getHudLayer(); }
		private void setLayerValue(int layer) { if(chat) HUDMod.chatLayer = layer; else if(cockpit) DangoBridge.setCockpitLyricsLayer(layer); else mod.setHudLayer(layer); }
	}
}