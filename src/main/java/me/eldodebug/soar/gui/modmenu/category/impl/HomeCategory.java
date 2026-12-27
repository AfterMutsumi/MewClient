package me.eldodebug.soar.gui.modmenu.category.impl;

import java.awt.Color;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.modmenu.GuiModMenu;
import me.eldodebug.soar.gui.modmenu.ModMenuTheme;
import me.eldodebug.soar.gui.modmenu.category.Category;
import me.eldodebug.soar.management.account.Account;
import me.eldodebug.soar.management.account.AccountManager;
import me.eldodebug.soar.management.account.AvatarManager;
import me.eldodebug.soar.integration.dango.DangoMusicApi;
import me.eldodebug.soar.management.color.AccentColor;
import me.eldodebug.soar.management.color.ColorManager;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.language.UiText;
import me.eldodebug.soar.management.mods.HUDMod;
import me.eldodebug.soar.management.mods.Mod;
import me.eldodebug.soar.management.mods.ModCategory;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.Icon;
import me.eldodebug.soar.management.nanovg.font.MaterialIcons;
import me.eldodebug.soar.management.music.Music;
import me.eldodebug.soar.management.music.MusicManager;
import me.eldodebug.soar.management.profile.MenuPrefs;
import me.eldodebug.soar.utils.ColorUtils;
import me.eldodebug.soar.utils.animation.simple.SimpleAnimation;
import me.eldodebug.soar.utils.mouse.MouseUtils;
import me.eldodebug.soar.utils.mouse.Scroll;
import net.minecraft.util.ResourceLocation;

public class HomeCategory extends Category {

	private static final float MARGIN = 24F;
	private static final float GAP = 14F;
	private static final float FAVORITE_HEADER = 38F;
	private static final float FAVORITE_ROW_HEIGHT = 30F;
	private static final float FAVORITE_ROW_GAP = 6F;
	private static final float FAVORITE_COLUMN_GAP = 12F;
	private static final float PANEL_COLUMN_GAP = 12F;
	private static final long TOOLTIP_DELAY_MS = 1000L;
	private static final float TOOLTIP_MAX_WIDTH = 224F;
	private static final float TOOLTIP_FONT_SIZE = 9.5F;
	private static final float TOOLTIP_LINE_HEIGHT = 13F;
	private static final float TOOLTIP_PAD_X = 10F;
	private static final float TOOLTIP_PAD_Y = 8F;
	private static final int TOOLTIP_MAX_LINES = 4;

	private final Scroll runningScroll = new Scroll();
	private final Scroll favoriteScroll = new Scroll();
	private final SimpleAnimation runningDualAnim = new SimpleAnimation(1.0F);
	private final SimpleAnimation favoriteDualAnim = new SimpleAnimation(1.0F);
	private boolean runningWasDual;
	private boolean favoriteWasDual;
	private Mod tooltipHoveredMod;
	private long tooltipHoverStart;
	private Mod tooltipMod;
	private boolean tooltipVisible;
	private float tooltipAnchorX;
	private float tooltipAnchorY;
	private final SimpleAnimation tooltipAnimation = new SimpleAnimation();

	// 换歌时封面淡入用；key 是「音源 + 歌名」，暂停/恢复不会触发重放
	private final SimpleAnimation musicCardAnimation = new SimpleAnimation(1.0F);
	private String musicCardKey;

	public HomeCategory(GuiModMenu parent) {
		super(parent, TranslateText.HOME, Icon.HOME, false);
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks) {

		Soar instance = Soar.getInstance();
		NanoVGManager nvg = instance.getNanoVGManager();
		ColorManager colorManager = instance.getColorManager();
		AccountManager accountManager = instance.getAccountManager();
		AccentColor currentColor = colorManager.getCurrentColor();

		float contentX = getX() + MARGIN;
		float contentY = getY() + 16F;
		float contentWidth = getWidth() - (MARGIN * 2F);
		float contentBottom = getY() + getHeight() - 16F;
		float contentHeight = contentBottom - contentY;
		float heroHeight = clamp(contentHeight * 0.42F, 148F, 196F);
		float heroWidth = contentWidth;
		float sideWidth = 0F;

		// Welcome hero
		File headFile = AvatarManager.getInstance().getAvatarFile(accountManager.getCurrentAccount());

		nvg.drawRoundedRect(contentX, contentY, heroWidth, heroHeight, 14, ModMenuTheme.surfaceContainer());
		nvg.drawGradientRoundedRect(contentX, contentY, 6, heroHeight, 3, currentColor.getColor1(), currentColor.getColor2());

		float avatarSize = clamp(heroHeight * 0.36F, 48F, 68F);
		float avatarY = contentY + ((heroHeight - avatarSize) / 2F);
		float textX = contentX + 22F + avatarSize + 18F;

		// 右侧 2x2 统计卡片区（先算好占位，左侧文字严格限制在剩余宽度内，杜绝重叠）
		float statsW = Math.min(252F, Math.max(196F, heroWidth * 0.34F));
		float statsX = contentX + heroWidth - statsW - 16F;
		float statsTop = contentY + 16F;
		float statsBottom = contentY + heroHeight - 16F;
		float tileGap = 8F;
		float tileW = (statsW - tileGap) / 2F;
		float tileH = (statsBottom - statsTop - tileGap) / 2F;
		float textMaxW = Math.max(110F, statsX - textX - 14F);

		if(headFile == null || !headFile.exists()) {
			nvg.drawPlayerHead(new ResourceLocation("textures/entity/steve.png"), contentX + 22F, avatarY, avatarSize, avatarSize, 14);
		}else {
			nvg.drawRoundedImage(headFile, contentX + 22F, avatarY, avatarSize, avatarSize, 14);
		}

		Account account = accountManager.getCurrentAccount();
		String names = account == null ? "-" : account.getName();
		float textY = contentY + (heroHeight / 2F) - 38F;

		nvg.drawText(nvg.getLimitText(TranslateText.WELCOME_TO_SOAR.getText(), 16F, Fonts.DEMIBOLD, textMaxW), textX, textY, ModMenuTheme.onSurface(), 16F, Fonts.DEMIBOLD);
		nvg.drawText(nvg.getLimitText(names, 12F, Fonts.MEDIUM, textMaxW - 16F), textX, textY + 24F, ModMenuTheme.primary(), 12F, Fonts.MEDIUM);
		float nameW = Math.min(nvg.getTextWidth(names, 12F, Fonts.MEDIUM), textMaxW - 16F);
		nvg.drawCircle(textX + nameW + 10F, textY + 31F, 3F, new java.awt.Color(52, 168, 83));
		nvg.drawText(nvg.getLimitText(UiText.get("ui.home.welcome_sub", "欢迎回来 · 今天也保持自己的节奏"), 8.5F, Fonts.REGULAR, textMaxW), textX, textY + 44F, ModMenuTheme.onSurfaceVariant(), 8.5F, Fonts.REGULAR);

		String version = "Mew Client";
		float versionWidth = nvg.getTextWidth(version, 9.5F, Fonts.MEDIUM) + 22F;
		float pillX = textX;
		float pillY = textY + 62F;
		boolean pillHovered = MouseUtils.isInside(mouseX, mouseY, pillX, pillY, versionWidth, 22F);
		nvg.drawRoundedRect(pillX, pillY, versionWidth, 22F, 11F,
				pillHovered ? ModMenuTheme.surfaceContainerHighest() : ModMenuTheme.surfaceContainerHigh());
		if(pillHovered) {
			nvg.drawOutlineRoundedRect(pillX, pillY, versionWidth, 22F, 11F, 1F, ColorUtils.applyAlpha(currentColor.getColor1(), 120));
		}
		nvg.drawCenteredTextMid(version, pillX + (versionWidth / 2F), pillY + 11F,
				pillHovered ? ModMenuTheme.primary() : ModMenuTheme.onSurfaceVariant(), 9.5F, Fonts.MEDIUM);

		int enabledCount = 0;
		int totalCount = 0;
		int hudCount = 0;
		for(Mod cm : instance.getModManager().getMods()) {
			if(cm.isHide()) continue;
			totalCount++;
			if(cm.isToggled()) enabledCount++;
			if(cm instanceof HUDMod) hudCount++;
		}
		int favCount = MenuPrefs.getInstance().getFavoriteCount();
		float nextChipX = pillX + versionWidth + 8F;
		String[] chips = new String[] { UiText.get("ui.home.running", "运行中") + " " + enabledCount, UiText.get("ui.home.favorite", "收藏") + " " + favCount };
		for(int ci = 0; ci < chips.length; ci++) {
			float cw = nvg.getTextWidth(chips[ci], 9F, Fonts.MEDIUM) + 18F;
			if(nextChipX + cw > statsX - 8F) break;
			nvg.drawRoundedRect(nextChipX, pillY, cw, 22F, 11F, ModMenuTheme.surfaceContainerLow());
			nvg.drawCenteredTextMid(chips[ci], nextChipX + cw / 2F, pillY + 11F, ModMenuTheme.onSurfaceVariant(), 9F, Fonts.MEDIUM);
			nextChipX += cw + 6F;
		}

		// 右侧 2x2 数据卡片：填充空白并提供一眼可见的状态
		String[][] tiles = new String[][] {
				{ UiText.get("ui.home.tile.running", "运行中功能"), String.valueOf(enabledCount) },
				{ UiText.get("ui.home.tile.favorite", "收藏功能"), String.valueOf(favCount) },
				{ UiText.get("ui.home.tile.all", "全部功能"), String.valueOf(totalCount) },
				{ UiText.get("ui.home.tile.hud", "HUD 功能"), String.valueOf(hudCount) }
		};
		for(int ti = 0; ti < 4; ti++) {
			int col = ti % 2, row = ti / 2;
			float tx = statsX + col * (tileW + tileGap);
			float ty = statsTop + row * (tileH + tileGap);
			boolean tileHovered = MouseUtils.isInside(mouseX, mouseY, tx, ty, tileW, tileH);
			nvg.drawRoundedRect(tx, ty, tileW, tileH, 11F, tileHovered ? ModMenuTheme.surfaceContainerHigh() : ModMenuTheme.surfaceContainerLow());
			nvg.drawOutlineRoundedRect(tx, ty, tileW, tileH, 11F, 1F, tileHovered ? ModMenuTheme.applyAlpha(ModMenuTheme.primary(), 160) : ModMenuTheme.outlineVariant());
			nvg.drawText(nvg.getLimitText(tiles[ti][0], 8.5F, Fonts.MEDIUM, tileW - 20F), tx + 12F, ty + 10F, ModMenuTheme.onSurfaceVariant(), 8.5F, Fonts.MEDIUM);
			nvg.drawText(tiles[ti][1], tx + 12F, ty + tileH - 29F, ti == 0 ? ModMenuTheme.primary() : ModMenuTheme.onSurface(), 18F, Fonts.DEMIBOLD);
		}

		// 下半区左右并排：左「运行中的功能」，右「收藏」
		ArrayList<Mod> runningMods = getRunningMods();
		ArrayList<Mod> favoriteMods = getFavoriteMods();
		int favoriteCount = MenuPrefs.getInstance().getFavoriteCount();
		int totalMods = getTotalMods();
		PanelLayout runningLayout = getPanelLayout(false);
		PanelLayout favoriteLayout = getPanelLayout(true);
		configurePanel(runningLayout, runningMods.size(), runningScroll);
		configurePanel(favoriteLayout, favoriteMods.size(), favoriteScroll);
		if(MouseUtils.isInside(mouseX, mouseY, runningLayout.x, runningLayout.top, runningLayout.width, runningLayout.height)) {
			runningScroll.onScroll();
		}else if(MouseUtils.isInside(mouseX, mouseY, favoriteLayout.x, favoriteLayout.top, favoriteLayout.width, favoriteLayout.height)) {
			favoriteScroll.onScroll();
		}
		runningScroll.onAnimation();
		favoriteScroll.onAnimation();

		Mod hoveredRunning = drawModPanel(nvg, mouseX, mouseY, runningLayout, UiText.get("ui.home.panel.running", "运行中的功能"), Icon.SLIDERS, runningMods,
				enabledCount + " / " + totalMods + "  " + UiText.get("ui.home.enabled_suffix", "已开启"), false, runningScroll);
		Mod hoveredFavorite = drawModPanel(nvg, mouseX, mouseY, favoriteLayout, UiText.get("ui.home.panel.favorite", "收藏功能"), Icon.STAR, favoriteMods,
				favoriteCount + " / " + totalMods + "  " + TranslateText.MODULE.getText(), true, favoriteScroll);
		updateTooltip(hoveredRunning != null ? hoveredRunning : hoveredFavorite, mouseX, mouseY, true);
		if(tooltipMod != null && tooltipAnimation.getValue() > 0.01F) {
			drawTooltip(nvg);
		}
	}

	private ArrayList<Mod> getRunningMods() {
		ArrayList<Mod> result = new ArrayList<Mod>();
		for(Mod m : Soar.getInstance().getModManager().getMods()) {
			if(!m.isHide() && m.isToggled()) result.add(m);
		}
		return result;
	}

	private PanelLayout getPanelLayout(boolean right) {
		PanelLayout layout = new PanelLayout();
		float contentY = getY() + 16F;
		float contentWidth = getWidth() - (MARGIN * 2F);
		float contentBottom = getY() + getHeight() - 16F;
		float contentHeight = contentBottom - contentY;
		float heroHeight = clamp(contentHeight * 0.42F, 148F, 196F);
		float panelWidth = (contentWidth - GAP) / 2.0F;
		layout.x = getX() + MARGIN + (right ? panelWidth + GAP : 0.0F);
		layout.top = contentY + heroHeight + GAP;
		layout.width = panelWidth;
		layout.height = contentBottom - layout.top;
		layout.listTop = layout.top + FAVORITE_HEADER;
		layout.listHeight = Math.max(0F, layout.top + layout.height - 10F - layout.listTop);
		return layout;
	}

	private void configurePanel(PanelLayout layout, int count, Scroll scroll) {
		layout.singleRows = Math.max(1, (int) ((layout.listHeight + FAVORITE_ROW_GAP) / (FAVORITE_ROW_HEIGHT + FAVORITE_ROW_GAP)));
		layout.dual = count > layout.singleRows;
		layout.columns = layout.dual ? 2 : 1;
		layout.rowsPerColumn = layout.dual ? Math.max(1, (count + 1) / 2) : Math.max(1, count);
		layout.rowWidth = (layout.width - 36F - (layout.columns - 1) * PANEL_COLUMN_GAP) / layout.columns;
		float contentH = layout.rowsPerColumn * FAVORITE_ROW_HEIGHT + Math.max(0, layout.rowsPerColumn - 1) * FAVORITE_ROW_GAP;
		scroll.setMaxScroll(Math.max(0F, contentH - layout.listHeight));
	}

	private Mod drawModPanel(NanoVGManager nvg, int mouseX, int mouseY, PanelLayout layout, String title, String icon,
			ArrayList<Mod> mods, String counter, boolean favoritePanel, Scroll scroll) {
		AccentColor accent = Soar.getInstance().getColorManager().getCurrentColor();
		nvg.drawRoundedRect(layout.x, layout.top, layout.width, layout.height, 16F, ModMenuTheme.surfaceContainer());
		float headerY = layout.top + 14F;
		boolean headerHovered = MouseUtils.isInside(mouseX, mouseY, layout.x, layout.top, layout.width, 34F);
		float arrowSize = 22F;
		float arrowX = layout.x + layout.width - 18F - arrowSize;
		float arrowY = headerY - 4F;
		nvg.drawRoundedRect(layout.x + 14F, layout.top + 10F, 26F, 26F, 13F, ModMenuTheme.surfaceContainerLow());
		nvg.drawCenteredTextMid(icon, layout.x + 27F, layout.top + 23F, headerHovered ? ModMenuTheme.primary() : ModMenuTheme.onSurfaceVariant(), 13F, Fonts.ICON);
		nvg.drawText(title, layout.x + 48F, headerY, ModMenuTheme.onSurface(), 13F, Fonts.DEMIBOLD);
		nvg.drawRoundedRect(arrowX, arrowY, arrowSize, arrowSize, arrowSize / 2F,
				headerHovered ? ModMenuTheme.surfaceContainerHigh() : ModMenuTheme.applyAlpha(ModMenuTheme.surfaceContainerLow(), 160));
		nvg.drawCenteredText(Icon.ARROW_RIGHT, arrowX + (arrowSize / 2F), arrowY + 5.5F,
				headerHovered ? ModMenuTheme.primary() : ModMenuTheme.onSurfaceVariant(), 12F, Fonts.ICON);
		nvg.drawText(counter, arrowX - 12F - nvg.getTextWidth(counter, 9.0F, Fonts.REGULAR), headerY + 3F,
				ModMenuTheme.onSurfaceVariant(), 9.0F, Fonts.REGULAR);

		if(mods.isEmpty()) {
			float cx = layout.x + layout.width / 2F;
			float cy = layout.listTop + layout.listHeight / 2F;
			nvg.drawCenteredText(icon, cx, cy - 36F, ModMenuTheme.applyAlpha(ModMenuTheme.onSurfaceVariant(), 55), 26F, Fonts.ICON);
			String emptyTitle = favoritePanel ? TranslateText.FAVORITE_EMPTY.getText() : UiText.get("ui.home.empty.running", "当前没有运行中的功能");
			String emptyHint = favoritePanel ? TranslateText.FAVORITE_EMPTY_HINT.getText() : UiText.get("ui.home.empty.running_hint", "在模组页打开功能后会出现在这里");
			nvg.drawCenteredText(emptyTitle, cx, cy - 4F, ModMenuTheme.onSurfaceVariant(), 10.0F, Fonts.MEDIUM);
			nvg.drawCenteredText(emptyHint, cx, cy + 14F, ModMenuTheme.applyAlpha(ModMenuTheme.onSurfaceVariant(), 150), 8.5F, Fonts.REGULAR);
			return null;
		}

		SimpleAnimation anim = favoritePanel ? favoriteDualAnim : runningDualAnim;
		boolean wasDual = favoritePanel ? favoriteWasDual : runningWasDual;
		if(layout.dual != wasDual) {
			if(favoritePanel) favoriteWasDual = layout.dual; else runningWasDual = layout.dual;
			anim.setValue(0.0F);
		}
		anim.setAnimation(1.0F, 12);
		float listScale = 0.88F + 0.12F * anim.getValue();
		Mod hoveredMod = null;
		nvg.save();
		nvg.scissor(layout.x + 10F, layout.listTop - 2F, layout.width - 20F, layout.listHeight + 4F);
		nvg.scale(layout.x + 18F, layout.listTop, layout.width - 36F, layout.listHeight, listScale);
		float scrollY = scroll.getValue();
		for(int i = 0; i < mods.size(); i++) {
			Mod m = mods.get(i);
			int col = layout.dual ? (i / layout.rowsPerColumn) : 0;
			int row = layout.dual ? (i % layout.rowsPerColumn) : i;
			float rowX = layout.x + 18F + col * (layout.rowWidth + PANEL_COLUMN_GAP);
			float rowY = layout.listTop + row * (FAVORITE_ROW_HEIGHT + FAVORITE_ROW_GAP) + scrollY;
			if(rowY + FAVORITE_ROW_HEIGHT < layout.listTop || rowY > layout.listTop + layout.listHeight) continue;
			boolean mouseInList = mouseX >= layout.x && mouseX <= layout.x + layout.width && mouseY >= layout.listTop && mouseY <= layout.listTop + layout.listHeight;
			boolean hovered = mouseInList && MouseUtils.isInside(mouseX, mouseY, rowX, rowY, layout.rowWidth, FAVORITE_ROW_HEIGHT);
			if(hovered) hoveredMod = m;
			float animation = m.getAnimation().getValue();
			m.getAnimation().setAnimation(m.isToggled() ? 1.0F : 0.0F, 11);
			nvg.drawRoundedRect(rowX, rowY, layout.rowWidth, FAVORITE_ROW_HEIGHT, 10F,
					hovered ? ModMenuTheme.surfaceContainerHigh() : ModMenuTheme.surfaceContainerLow());
			if(hovered) {
				nvg.drawOutlineRoundedRect(rowX, rowY, layout.rowWidth, FAVORITE_ROW_HEIGHT, 10F, 1F,
						ColorUtils.applyAlpha(accent.getColor1(), 130));
			}
			nvg.drawRoundedRect(rowX + 8F, rowY + 7F, 16F, 16F, 6F,
					ModMenuTheme.mix(ModMenuTheme.surfaceContainerHigh(), ModMenuTheme.primaryContainer(), animation));
			nvg.drawCenteredTextMid(getModIcon(m), rowX + 16F, rowY + 15F,
					ModMenuTheme.mix(ModMenuTheme.onSurfaceVariant(), ModMenuTheme.onPrimaryContainer(), animation), 11F, Fonts.MATERIAL);
			float textMax = layout.rowWidth - (favoritePanel ? 94F : 64F);
			nvg.drawText(nvg.getLimitText(m.getName(), 10.5F, Fonts.MEDIUM, textMax), rowX + 32F, rowY + 10F,
					ModMenuTheme.onSurface(), 10.5F, Fonts.MEDIUM);
			if(favoritePanel) {
				nvg.drawCenteredTextMid(MaterialIcons.STAR, rowX + layout.rowWidth - 44F, rowY + 15F,
						ModMenuTheme.primary(), 14F, Fonts.MATERIAL);
			}
			float switchX = rowX + layout.rowWidth - 34F;
			float switchY = rowY + 6F;
			nvg.drawRoundedRect(switchX, switchY, 30F, 16F, 8F,
					ModMenuTheme.mix(ModMenuTheme.surfaceContainerHighest(), ModMenuTheme.primary(), animation));
			nvg.drawRoundedRect(switchX + 2F + (animation * 14F), switchY + 2F, 12F, 12F, 6F, Color.WHITE);
		}
		nvg.restore();
		// 列表滚动到标题下方时，用面板同色渐变羽化上下裁切边，避免出现生硬横向分隔线。
		Color panelColor = ModMenuTheme.surfaceContainer();
		float fadeX = layout.x + 10F;
		float fadeW = layout.width - 20F;
		float fadeH = 18F;
		nvg.drawVerticalGradientRect(fadeX, layout.listTop - 2F, fadeW, fadeH, panelColor, ModMenuTheme.applyAlpha(panelColor, 0));
		float bottomH = 12F;
		float bottomY = layout.listTop + layout.listHeight - bottomH + 2F;
		nvg.drawVerticalGradientRect(fadeX, bottomY, fadeW, bottomH, ModMenuTheme.applyAlpha(panelColor, 0), panelColor);
		return hoveredMod;
	}

	private void openRunningList() {
		Category c = getParent().getCategoryByClass(ModuleCategory.class);
		if(c instanceof ModuleCategory) {
			ModuleCategory mc = (ModuleCategory) c;
			getParent().setCurrentCategory(mc);
			mc.showRunning();
		}
	}

	/** 主页右侧四个统计卡片：点击跳到模组页对应筛选。 */
	private boolean handleHeroTileClick(int mouseX, int mouseY) {
		float contentX = getX() + MARGIN;
		float contentY = getY() + 16F;
		float contentWidth = getWidth() - (MARGIN * 2F);
		float contentBottom = getY() + getHeight() - 16F;
		float heroHeight = clamp((contentBottom - contentY) * 0.42F, 148F, 196F);
		float statsW = Math.min(252F, Math.max(196F, contentWidth * 0.34F));
		float statsX = contentX + contentWidth - statsW - 16F;
		float statsTop = contentY + 16F;
		float statsBottom = contentY + heroHeight - 16F;
		float tileGap = 8F;
		float tileW = (statsW - tileGap) / 2F;
		float tileH = (statsBottom - statsTop - tileGap) / 2F;
		for(int ti = 0; ti < 4; ti++) {
			int col = ti % 2, row = ti / 2;
			float tx = statsX + col * (tileW + tileGap);
			float ty = statsTop + row * (tileH + tileGap);
			if(!MouseUtils.isInside(mouseX, mouseY, tx, ty, tileW, tileH)) continue;
			ModuleCategory moduleCategory = (ModuleCategory) getParent().getCategoryByClass(ModuleCategory.class);
			if(moduleCategory == null) return false;
			getParent().setCurrentCategory(moduleCategory);
			switch(ti) {
				case 0:
					moduleCategory.showRunning();
					break;
				case 1:
					moduleCategory.showFavorites();
					break;
				case 2:
					moduleCategory.setOnlyEnabled(false);
					moduleCategory.setFilterCategory(ModCategory.ALL);
					break;
				default:
					moduleCategory.setOnlyEnabled(false);
					moduleCategory.setFilterCategory(ModCategory.HUD);
					break;
			}
			return true;
		}
		return false;
	}

	@Override
	public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
		if(mouseButton != 0) {
			return;
		}
		if(handleHeroTileClick(mouseX, mouseY)) {
			return;
		}

		// 版本胶囊：打开更新内容悬浮窗
		float pillClickY = getY() + 16F;
		float pillContentWidth = getWidth() - (MARGIN * 2F);
		float pillHeroHeight = clamp((getHeight() - 32F) * 0.42F, 148F, 196F);
		float pillAvatarSize = clamp(pillHeroHeight * 0.40F, 52F, 76F);
		float pillTextX = getX() + MARGIN + 22F + pillAvatarSize + 18F;
		float pillTextY = pillClickY + (pillHeroHeight / 2F) - 38F;
		float pillWidth = Soar.getInstance().getNanoVGManager().getTextWidth("Mew Client", 9.5F, Fonts.MEDIUM) + 22F;
		if(MouseUtils.isInside(mouseX, mouseY, pillTextX, pillTextY + 46F, pillWidth, 22F)) {
			getParent().openChangelogOverlay();
			return;
		}

		PanelLayout runningLayout = getPanelLayout(false);
		ArrayList<Mod> runningMods = getRunningMods();
		configurePanel(runningLayout, runningMods.size(), runningScroll);
		if(MouseUtils.isInside(mouseX, mouseY, runningLayout.x, runningLayout.top, runningLayout.width, runningLayout.height)) {
			int hit = hitPanelRow(runningLayout, runningMods, runningScroll, mouseX, mouseY);
			if(hit >= 0) {
				runningMods.get(hit).toggle();
			}else {
				openRunningList();
			}
			return;
		}

		PanelLayout favoriteLayout = getPanelLayout(true);
		ArrayList<Mod> favoriteMods = getFavoriteMods();
		configurePanel(favoriteLayout, favoriteMods.size(), favoriteScroll);
		if(MouseUtils.isInside(mouseX, mouseY, favoriteLayout.x, favoriteLayout.top, favoriteLayout.width, favoriteLayout.height)) {
			int hit = hitPanelRow(favoriteLayout, favoriteMods, favoriteScroll, mouseX, mouseY);
			if(hit >= 0) {
				Mod m = favoriteMods.get(hit);
				int col = favoriteLayout.dual ? (hit / favoriteLayout.rowsPerColumn) : 0;
				int row = favoriteLayout.dual ? (hit % favoriteLayout.rowsPerColumn) : hit;
				float rowX = favoriteLayout.x + 18F + col * (favoriteLayout.rowWidth + PANEL_COLUMN_GAP);
				float rowY = favoriteLayout.listTop + row * (FAVORITE_ROW_HEIGHT + FAVORITE_ROW_GAP) + favoriteScroll.getValue();
				if(MouseUtils.isInside(mouseX, mouseY, rowX + favoriteLayout.rowWidth - 54F, rowY + 3F, 22F, FAVORITE_ROW_HEIGHT - 6F)) {
					MenuPrefs.getInstance().toggleFavorite(m.getNameKey());
				}else {
					m.toggle();
				}
			}else {
				openFavoriteList();
			}
			return;
		}
	}


	private int hitPanelRow(PanelLayout layout, ArrayList<Mod> mods, Scroll scroll, int mouseX, int mouseY) {
		if(mouseX < layout.x + 10F || mouseX > layout.x + layout.width - 10F) return -1;
		if(mouseY < layout.listTop || mouseY > layout.listTop + layout.listHeight) return -1;
		float scrollY = scroll.getValue();
		for(int i = 0; i < mods.size(); i++) {
			int col = layout.dual ? (i / layout.rowsPerColumn) : 0;
			int row = layout.dual ? (i % layout.rowsPerColumn) : i;
			float rowX = layout.x + 18F + col * (layout.rowWidth + PANEL_COLUMN_GAP);
			float rowY = layout.listTop + row * (FAVORITE_ROW_HEIGHT + FAVORITE_ROW_GAP) + scrollY;
			if(MouseUtils.isInside(mouseX, mouseY, rowX, rowY, layout.rowWidth, FAVORITE_ROW_HEIGHT)) return i;
		}
		return -1;
	}

	private void updateTooltip(Mod hovered, int mouseX, int mouseY, boolean allowed) {
		long now = System.currentTimeMillis();
		if(!allowed) hovered = null;
		if(hovered != tooltipHoveredMod) { tooltipHoveredMod = hovered; tooltipHoverStart = now; }
		boolean show = hovered != null && now - tooltipHoverStart >= TOOLTIP_DELAY_MS;
		if(show && !tooltipVisible) { tooltipMod = hovered; tooltipAnchorX = mouseX; tooltipAnchorY = mouseY; tooltipAnimation.setValue(0F); }
		tooltipVisible = show;
		tooltipAnimation.setAnimation(show ? 1F : 0F, 16);
		if(!show && tooltipAnimation.getValue() < 0.01F && tooltipMod != null) { tooltipMod = null; tooltipAnimation.setValue(0F); }
	}

	private void drawTooltip(NanoVGManager nvg) {
		float progress = tooltipAnimation.getValue();
		if(progress <= 0.01F || tooltipMod == null) return;
		ArrayList<String> lines = wrapTooltipText(nvg, tooltipMod.getDescription(), TOOLTIP_MAX_WIDTH);
		if(lines.isEmpty()) return;
		float textWidth = 0F;
		for(String line : lines) textWidth = Math.max(textWidth, nvg.getTextWidth(line, TOOLTIP_FONT_SIZE, Fonts.REGULAR));
		float boxWidth = textWidth + TOOLTIP_PAD_X * 2F;
		float boxHeight = lines.size() * TOOLTIP_LINE_HEIGHT + TOOLTIP_PAD_Y * 2F;
		float minX = getParent().getX() + 8F;
		float minY = getParent().getY() + 8F;
		float maxX = getParent().getX() + getParent().getWidth() - boxWidth - 8F;
		float maxY = getParent().getY() + getParent().getHeight() - boxHeight - 8F;
		float x = tooltipAnchorX + 14F;
		float y = tooltipAnchorY + 16F;
		if(x > maxX) x = tooltipAnchorX - boxWidth - 14F;
		if(y > maxY) y = tooltipAnchorY - boxHeight - 12F;
		x = Math.max(minX, Math.min(x, maxX));
		y = Math.max(minY, Math.min(y, maxY));
		float scale = 0.6F + 0.4F * progress;
		nvg.save();
		nvg.scale(tooltipAnchorX, tooltipAnchorY, scale);
		nvg.setAlpha(progress);
		nvg.drawShadow(x, y, boxWidth, boxHeight, 9F, 10);
		nvg.drawRoundedRect(x, y, boxWidth, boxHeight, 9F, ModMenuTheme.surfaceContainerHighest());
		nvg.drawOutlineRoundedRect(x, y, boxWidth, boxHeight, 9F, 1F, ModMenuTheme.applyAlpha(ModMenuTheme.primary(), 120));
		for(int i = 0; i < lines.size(); i++) {
			nvg.drawTextMid(lines.get(i), x + TOOLTIP_PAD_X, y + TOOLTIP_PAD_Y + i * TOOLTIP_LINE_HEIGHT + TOOLTIP_LINE_HEIGHT / 2F,
					ModMenuTheme.onSurface(), TOOLTIP_FONT_SIZE, Fonts.REGULAR);
		}
		nvg.restore();
	}

	private ArrayList<String> wrapTooltipText(NanoVGManager nvg, String text, float maxWidth) {
		ArrayList<String> lines = new ArrayList<String>();
		String remaining = text == null ? "" : text.trim();
		while(!remaining.isEmpty() && lines.size() < TOOLTIP_MAX_LINES) {
			int end = 0;
			while(end < remaining.length() && nvg.getTextWidth(remaining.substring(0, end + 1), TOOLTIP_FONT_SIZE, Fonts.REGULAR) <= maxWidth) end++;
			if(end == 0) end = 1;
			if(end < remaining.length()) {
				int space = remaining.lastIndexOf(' ', end - 1);
				if(space > 0 && space >= end - 12) end = space;
			}
			lines.add(remaining.substring(0, end).trim());
			remaining = remaining.substring(end).trim();
		}
		if(!remaining.isEmpty() && !lines.isEmpty()) {
			String last = lines.get(lines.size() - 1);
			while(last.length() > 1 && nvg.getTextWidth(last + "...", TOOLTIP_FONT_SIZE, Fonts.REGULAR) > maxWidth) last = last.substring(0, last.length() - 1);
			lines.set(lines.size() - 1, last + "...");
		}
		return lines;
	}

	private void openFavoriteList() {

		Category moduleCategory = getParent().getCategoryByClass(ModuleCategory.class);

		if(moduleCategory instanceof ModuleCategory) {
			getParent().setCurrentCategory(moduleCategory);
			((ModuleCategory) moduleCategory).showFavorites();
		}
	}

	private ArrayList<Mod> getFavoriteMods() {

		ArrayList<Mod> result = new ArrayList<Mod>();
		List<String> favorites = MenuPrefs.getInstance().getFavorites();
		ArrayList<Mod> mods = Soar.getInstance().getModManager().getMods();

		for(String nameKey : favorites) {

			if(nameKey == null) {
				continue;
			}

			for(Mod m : mods) {

				if(nameKey.equals(m.getNameKey()) && !m.isHide()) {
					result.add(m);
					break;
				}
			}
		}

		return result;
	}

	private String getModIcon(Mod m) {

		Category moduleCategory = getParent().getCategoryByClass(ModuleCategory.class);

		if(moduleCategory instanceof ModuleCategory) {
			return ((ModuleCategory) moduleCategory).getModIconFor(m);
		}

		return Icon.SLIDERS;
	}

	private FavoriteLayout getFavoriteLayout() {

		FavoriteLayout layout = new FavoriteLayout();

		float contentY = getY() + 16F;
		float contentWidth = getWidth() - (MARGIN * 2F);
		float contentBottom = getY() + getHeight() - 16F;
		float contentHeight = contentBottom - contentY;
		float heroHeight = clamp(contentHeight * 0.42F, 148F, 196F);

		layout.top = contentY + heroHeight + GAP;
		layout.height = contentBottom - layout.top;
		layout.listTop = layout.top + FAVORITE_HEADER;
		layout.listHeight = Math.max(0F, layout.top + layout.height - 10F - layout.listTop);
		layout.columns = Math.max(1, (int) ((contentWidth - 36F + FAVORITE_COLUMN_GAP) / 220F));
		layout.rowsPerColumn = Math.max(1, (int) ((layout.listHeight + FAVORITE_ROW_GAP) / (FAVORITE_ROW_HEIGHT + FAVORITE_ROW_GAP)));
		layout.rowWidth = (contentWidth - 36F - (FAVORITE_COLUMN_GAP * (layout.columns - 1))) / layout.columns;
		layout.contentX = getX() + MARGIN;

		return layout;
	}

	// ══════════════════════════════════════════════════════════════════
	//  右侧播放卡（原更新日志卡片的位置）
	// ══════════════════════════════════════════════════════════════════

	/**
	 * 播放卡该显示哪一路音源。
	 *
	 * <p>判断依据是「现在谁在出声」：网易云在播显示网易云，本地在播显示本地。
	 * 两边都在播或都停着时，谁有内容显示谁；都有内容时优先网易云——音乐页有
	 * {@code lastStartedDango} 记最后一次开播，这里拿不到那个状态，就不假装知道。</p>
	 */
	private boolean isDangoActive(MusicManager musicManager) {

		boolean dangoHas = DangoMusicApi.isAvailable() && DangoMusicApi.hasTrack();
		boolean localHas = musicManager.getCurrentMusic() != null;
		boolean dangoPlaying = dangoHas && DangoMusicApi.isPlaying();
		boolean localPlaying = localHas && musicManager.isPlaying();

		if(dangoPlaying != localPlaying) {
			return dangoPlaying;
		}

		if(dangoHas != localHas) {
			return dangoHas;
		}

		return dangoHas;
	}

	private void drawMusicCard(NanoVGManager nvg, int mouseX, int mouseY, MusicCardLayout layout) {

		Soar instance = Soar.getInstance();
		AccentColor accent = instance.getColorManager().getCurrentColor();
		MusicManager musicManager = instance.getMusicManager();

		float x = layout.x;
		float y = layout.y;
		float width = layout.width;
		float height = layout.height;

		boolean dango = isDangoActive(musicManager);
		Object dangoTrack = dango ? DangoMusicApi.current() : null;
		Music localTrack = dango ? null : musicManager.getCurrentMusic();
		boolean hasTrack = dango ? dangoTrack != null : localTrack != null;
		boolean playing = dango ? DangoMusicApi.isPlaying() : musicManager.isPlaying();

		boolean hovered = MouseUtils.isInside(mouseX, mouseY, x, y, width, height);

		nvg.drawRoundedRect(x, y, width, height, 14, ModMenuTheme.surfaceContainer());

		if(hovered) {
			nvg.drawOutlineRoundedRect(x, y, width, height, 14, 1F,
					ColorUtils.applyAlpha(accent.getColor1(), 140));
		}

		// ── 标题行 ────────────────────────────────────────────────────
		nvg.drawCenteredTextMid(MaterialIcons.LIBRARY_MUSIC, x + 24F, y + 22F,
				ModMenuTheme.primary(), 13F, Fonts.MATERIAL);
		nvg.drawText(TranslateText.MUSIC.getText(), x + 36F, y + 14F, ModMenuTheme.onSurface(), 13, Fonts.DEMIBOLD);
		nvg.drawRect(x + 16F, y + 36F, width - 32F, 1, ModMenuTheme.outlineVariant());

		// ── 封面 ──────────────────────────────────────────────────────
		String trackName = dango
				? (dangoTrack == null ? TranslateText.NOTHING_IS_PLAYING.getText() : DangoMusicApi.nameOf(dangoTrack))
				: (localTrack == null ? TranslateText.NOTHING_IS_PLAYING.getText() : localTrack.getName());
		String artists = dango
				? (dangoTrack == null ? "" : DangoMusicApi.artistsOf(dangoTrack))
				: "";

		// 换歌时封面淡入：key 带上音源，本地与网易云的同名歌不会互相顶掉动画
		String key = (dango ? "d:" : "l:") + trackName;
		if(!key.equals(musicCardKey)) {
			musicCardKey = key;
			musicCardAnimation.setValue(0F);
		}
		musicCardAnimation.setAnimation(1.0F, 14);
		float coverAlpha = Math.max(0.25F, Math.min(1.0F, musicCardAnimation.getValue()));

		float coverSize = 72F;
		float coverX = x + 16F;
		float coverY = y + 44F;

		ResourceLocation dangoCover = (dango && dangoTrack != null) ? DangoMusicApi.coverOf(dangoTrack) : null;
		File localCover = (!dango && localTrack != null) ? localTrack.getIcon() : null;

		if(dangoCover != null) {
			nvg.drawRoundedTexture(dangoCover, coverX, coverY, coverSize, coverSize, 12, coverAlpha);
		}else if(localCover != null) {
			nvg.drawRoundedImage(localCover, coverX, coverY, coverSize, coverSize, 12, coverAlpha);
		}else {
			nvg.drawRoundedImage(new ResourceLocation("soar/music.png"), coverX, coverY, coverSize, coverSize, 12);
		}

		// ── 歌名 / 歌手 / 音源 ────────────────────────────────────────
		float textX = coverX + coverSize + 12F;
		float textWidth = Math.max(60F, x + width - 16F - textX);

		nvg.drawText(nvg.getLimitText(trackName, 11.5F, Fonts.MEDIUM, textWidth), textX, y + 48F,
				hasTrack ? ModMenuTheme.onSurface() : ModMenuTheme.onSurfaceVariant(), 11.5F, Fonts.MEDIUM);

		if(!artists.isEmpty()) {
			nvg.drawText(nvg.getLimitText(artists, 9.5F, Fonts.REGULAR, textWidth), textX, y + 68F,
					ModMenuTheme.onSurfaceVariant(), 9.5F, Fonts.REGULAR);
		}

		if(!hasTrack) {
			nvg.drawText(nvg.getLimitText(TranslateText.MUSIC_CARD_HINT.getText(), 9F, Fonts.REGULAR, textWidth),
					textX, y + 68F, ModMenuTheme.applyAlpha(ModMenuTheme.onSurfaceVariant(), 160), 9F, Fonts.REGULAR);
		}

		if(hasTrack) {
			String source = dango ? TranslateText.DANGO_SOURCE.getText() : TranslateText.DANGO_NAV_LOCAL.getText();
			float sourceWidth = nvg.getTextWidth(source, 8.5F, Fonts.MEDIUM) + 16F;
			float sourceHeight = 16F;
			float sourceY = y + 88F;
			nvg.drawRoundedRect(textX, sourceY, sourceWidth, sourceHeight, 8F, ModMenuTheme.surfaceContainerHigh());
			nvg.drawCenteredText(source, textX + (sourceWidth / 2F), sourceY + 3.5F,
					ModMenuTheme.onSurfaceVariant(), 8.5F, Fonts.MEDIUM);
		}

		// ── 进度 ──────────────────────────────────────────────────────
		long total = dango ? DangoMusicApi.durationMs()
				: (long) (musicManager.getEndTime() * 1000F);
		long now = dango ? DangoMusicApi.positionMs()
				: (long) (musicManager.getCurrentTime() * 1000F);
		total = Math.max(0L, total);
		now = Math.max(0L, Math.min(total, now));

		float barX = x + 16F;
		float barWidth = width - 32F;
		float barY = y + 120F;

		nvg.drawRoundedRect(barX, barY, barWidth, 4, 2, ModMenuTheme.surfaceContainerHighest());
		if(total > 0L) {
			float filled = Math.max(3F, barWidth * ((float) now / (float) total));
			nvg.drawGradientRoundedRect(barX, barY, filled, 4, 2, accent.getColor1(), accent.getColor2());
		}

		if(total > 0L) {
			nvg.drawText(formatDuration(now), barX, barY + 8F, ModMenuTheme.onSurfaceVariant(), 8.5F, Fonts.REGULAR);
			String totalText = formatDuration(total);
			nvg.drawText(totalText, x + width - 16F - nvg.getTextWidth(totalText, 8.5F, Fonts.REGULAR), barY + 8F,
					ModMenuTheme.onSurfaceVariant(), 8.5F, Fonts.REGULAR);
		}

		// ── 控制 ──────────────────────────────────────────────────────
		float centerX = layout.centerX;
		float playSize = layout.playSize;
		float playX = layout.playX;
		float playY = layout.playY;

		int controlAlpha = hasTrack ? 255 : 70;

		nvg.drawRoundedRect(layout.prevX, layout.sideY, layout.sideSize, layout.sideSize, layout.sideSize / 2F,
				ModMenuTheme.applyAlpha(ModMenuTheme.surfaceContainerHigh(), controlAlpha));
		nvg.drawCenteredTextMid(Icon.BACK, layout.prevX + (layout.sideSize / 2F), layout.sideY + (layout.sideSize / 2F),
				ModMenuTheme.applyAlpha(ModMenuTheme.onSurface(), controlAlpha), 12F, Fonts.ICON);

		nvg.drawRoundedRect(layout.nextX, layout.sideY, layout.sideSize, layout.sideSize, layout.sideSize / 2F,
				ModMenuTheme.applyAlpha(ModMenuTheme.surfaceContainerHigh(), controlAlpha));
		nvg.drawCenteredTextMid(Icon.FORWARD, layout.nextX + (layout.sideSize / 2F), layout.sideY + (layout.sideSize / 2F),
				ModMenuTheme.applyAlpha(ModMenuTheme.onSurface(), controlAlpha), 12F, Fonts.ICON);

		if(hasTrack && playing) {
			nvg.drawGradientRoundedRect(playX, playY, playSize, playSize, playSize / 2F,
					accent.getColor1(), accent.getColor2());
			nvg.drawCenteredTextMid(Icon.PAUSE, centerX, playY + (playSize / 2F), Color.WHITE, 14F, Fonts.ICON);
		}else if(hasTrack) {
			nvg.drawGradientRoundedRect(playX, playY, playSize, playSize, playSize / 2F,
					accent.getColor1(), accent.getColor2());
			nvg.drawCenteredTextMid(Icon.PLAY, centerX, playY + (playSize / 2F), Color.WHITE, 14F, Fonts.ICON);
		}else {
			nvg.drawRoundedRect(playX, playY, playSize, playSize, playSize / 2F,
					ModMenuTheme.applyAlpha(ModMenuTheme.surfaceContainerHigh(), controlAlpha));
			nvg.drawCenteredTextMid(Icon.PLAY, centerX, playY + (playSize / 2F),
					ModMenuTheme.applyAlpha(ModMenuTheme.onSurfaceVariant(), controlAlpha), 14F, Fonts.ICON);
		}

		// ── 右下角入口 ────────────────────────────────────────────────
		String open = TranslateText.MUSIC.getText();
		float openWidth = nvg.getTextWidth(open, 8.5F, Fonts.MEDIUM);
		float openX = x + width - 16F - openWidth - 10F;
		Color openColor = hovered ? ModMenuTheme.primary() : ModMenuTheme.applyAlpha(ModMenuTheme.onSurfaceVariant(), 170);
		nvg.drawText(open, openX, y + height - 30F, openColor, 8.5F, Fonts.MEDIUM);
		nvg.drawCenteredTextMid(Icon.ARROW_RIGHT, openX + openWidth + 7F, y + height - 25F, openColor, 8F, Fonts.ICON);
	}

	private void handleMusicCardClick(int mouseX, int mouseY, MusicCardLayout layout) {

		MusicManager musicManager = Soar.getInstance().getMusicManager();
		boolean dango = isDangoActive(musicManager);
		boolean hasTrack = dango ? DangoMusicApi.hasTrack() : musicManager.getCurrentMusic() != null;

		if(hasTrack) {

			if(MouseUtils.isInside(mouseX, mouseY, layout.playX, layout.playY, layout.playSize, layout.playSize)) {
				if(dango) {
					DangoMusicApi.togglePlayPause();
				}else {
					musicManager.switchPlayBack();
				}
				return;
			}

			if(MouseUtils.isInside(mouseX, mouseY, layout.prevX, layout.sideY, layout.sideSize, layout.sideSize)) {
				if(dango) {
					DangoMusicApi.playPrev();
				}else {
					musicManager.back();
				}
				return;
			}

			if(MouseUtils.isInside(mouseX, mouseY, layout.nextX, layout.sideY, layout.sideSize, layout.sideSize)) {
				if(dango) {
					DangoMusicApi.playNext();
				}else {
					musicManager.next();
				}
				return;
			}
		}

		// 其余位置（含没有歌的时候整个卡片）都跳去音乐页
		Category musicCategory = getParent().getCategoryByClass(MusicCategory.class);

		if(musicCategory != null) {
			getParent().setCurrentCategory(musicCategory);
		}
	}

	private MusicCardLayout getMusicCardLayout() {

		MusicCardLayout layout = new MusicCardLayout();

		float contentY = getY() + 16F;
		float contentWidth = getWidth() - (MARGIN * 2F);
		float contentBottom = getY() + getHeight() - 16F;
		float contentHeight = contentBottom - contentY;
		float heroHeight = clamp(contentHeight * 0.42F, 148F, 196F);
		float heroWidth = Math.max(300F, Math.min(contentWidth - 260F, (contentWidth - GAP) * 0.58F));

		layout.x = getX() + MARGIN + heroWidth + GAP;
		layout.y = contentY;
		layout.width = contentWidth - heroWidth - GAP;
		layout.height = heroHeight;

		// 控件矩形在小窗（heroHeight 148）到宽屏（196）之间都不与封面/进度条重叠：
		// 进度条固定在 y+120，按钮从底边往上 46，两个极值下都还留着 10 以上的间距。
		layout.centerX = layout.x + (layout.width / 2F);
		layout.playSize = 34F;
		layout.playX = layout.centerX - (layout.playSize / 2F);
		layout.playY = layout.y + layout.height - 46F;
		layout.prevX = layout.centerX - 58F;
		layout.nextX = layout.centerX + 32F;
		layout.sideY = layout.y + layout.height - 42F;
		layout.sideSize = 26F;

		return layout;
	}

	/** 毫秒转 m:ss；音乐页有一份同名实现，但那边是实例方法，这里只需要一个纯函数。 */
	private static String formatDuration(long ms) {

		long total = Math.max(0L, ms) / 1000L;

		return (total / 60L) + ":" + ((total % 60L) < 10L ? "0" : "") + (total % 60L);
	}

	private class MusicCardLayout {

		private float x;
		private float y;
		private float width;
		private float height;

		// 命中区，绘制与点击共用同一份，避免两处各推一遍
		private float centerX;
		private float playX;
		private float playY;
		private float playSize;
		private float prevX;
		private float nextX;
		private float sideY;
		private float sideSize;
	}

	private static float clamp(float value, float min, float max) {
		return Math.max(min, Math.min(max, value));
	}

	private int getTotalMods() {

		Category moduleCategory = getParent().getCategoryByClass(ModuleCategory.class);

		if(moduleCategory instanceof ModuleCategory) {
			return ((ModuleCategory) moduleCategory).getTotalMods();
		}

		return Soar.getInstance().getModManager().getMods().size();
	}

	private class FavoriteLayout {

		private float contentX;
		private float top;
		private float height;
		private float listTop;
		private float listHeight;
		private int columns;
		private int rowsPerColumn;
		private float rowWidth;

		private float rowX(int index) {
			return contentX + 18F + ((index / rowsPerColumn) * (rowWidth + FAVORITE_COLUMN_GAP));
		}

		private float rowY(int index) {
			return listTop + ((index % rowsPerColumn) * (FAVORITE_ROW_HEIGHT + FAVORITE_ROW_GAP));
		}
	}
	private class PanelLayout {
		private float x;
		private float top;
		private float width;
		private float height;
		private float listTop;
		private float listHeight;
		private float rowWidth;
		private int capacity;
		private int singleRows;
		private int columns;
		private int rowsPerColumn;
		private boolean dual;
	}
}
