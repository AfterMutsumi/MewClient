package me.eldodebug.soar.gui.modmenu.category.impl.setting.impl;

import java.awt.Color;
import java.io.File;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.modmenu.ModMenuTheme;
import me.eldodebug.soar.gui.modmenu.category.impl.SettingCategory;
import me.eldodebug.soar.gui.modmenu.category.impl.setting.SettingScene;
import me.eldodebug.soar.management.account.Account;
import me.eldodebug.soar.management.account.AvatarManager;
import me.eldodebug.soar.management.color.AccentColor;
import me.eldodebug.soar.management.color.ColorManager;
import me.eldodebug.soar.management.color.Theme;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.mods.impl.GlobalSettingsMod;
import me.eldodebug.soar.management.mods.settings.impl.ColorSetting;
import me.eldodebug.soar.management.mods.settings.impl.ComboSetting;
import me.eldodebug.soar.management.mods.settings.impl.combo.Option;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.Icon;
import me.eldodebug.soar.management.profile.MenuPrefs;
import me.eldodebug.soar.ui.comp.impl.CompColorPicker;
import me.eldodebug.soar.utils.ColorUtils;
import me.eldodebug.soar.utils.animation.simple.SimpleAnimation;
import me.eldodebug.soar.utils.file.FileUtils;
import me.eldodebug.soar.utils.mouse.MouseUtils;
import me.eldodebug.soar.utils.mouse.Scroll;
import net.minecraft.util.ResourceLocation;

public class AppearanceScene extends SettingScene {

	private static final float[] SCALE_OPTIONS = {0.75F, 0.9F, 1.0F, 1.25F, 1.5F, 2.0F};
	private static final String[] SCALE_LABELS = {"75%", "90%", "100%", "125%", "150%", "200%"};

	// 卡片几何。全部集中在这里，绘制和点击用同一套算术，避免两边各写一份数字后错位。
	private static final float CARD_GAP = 10F;
	private static final float THEME_CARD_HEIGHT = 92F;
	private static final float ACCENT_CARD_HEIGHT = 104F;
	private static final float HUD_CARD_HEIGHT = 104F;
	private static final float PREF_CARD_HEIGHT = 110F;

	private static final float CHIP_HEIGHT = 26F;
	private static final float CHIP_GAP = 6F;
	private static final float CHIP_ROW_OFFSET = 30F;
	private static final float COLOR_ROW_OFFSET = 66F;

	private static final float PICKER_SCALE = 0.8F;
	// CompColorPicker 把色块画在 (x + 106 * scale, y)，展开面板从 y + 26 * scale 开始。
	private static final float PICKER_POPUP_OFFSET = 26F * PICKER_SCALE;

	// 展开后的内容是一个正方形：色盘 100 * scale，色相条右边和透明度条下边都到 118 * scale。
	private static final float PICKER_CONTENT_SIZE = 118F * PICKER_SCALE;
	// 弹层容器四周的内边距，以及容器顶边到按钮底边的间距。
	private static final float PICKER_PADDING = 8F;
	private static final float PICKER_POPUP_GAP = 6F;
	private static final float PICKER_POPUP_SIZE = PICKER_CONTENT_SIZE + (PICKER_PADDING * 2F);

	// CompColorPicker 自己只把内容下移 26 * scale，凑不出「按钮下方 6px + 8px 内边距」，
	// 差额交给 setPopupOffsetY，容器和色盘用同一个偏移算，不会各画各的。
	private static final float PICKER_POPUP_SHIFT = PICKER_POPUP_GAP + PICKER_PADDING - PICKER_POPUP_OFFSET
			+ ((CHIP_HEIGHT + (16F * PICKER_SCALE)) / 2F);

	private Scroll scroll = new Scroll();
	private CompColorPicker hudColorPicker;
	private SimpleAnimation popupAnimation = new SimpleAnimation();

	public AppearanceScene(SettingCategory parent) {
		super(parent, TranslateText.APPEARANCE, TranslateText.APPEARANCE_DESCRIPTION, Icon.MONITOR);
	}

	@Override
	public void initGui() {
		// 重进菜单时收起取色器：否则上次留下的展开状态会盖住下面的偏好卡片。
		if(hudColorPicker != null) {
			hudColorPicker.setOpen(false);
		}
		// 弹层动画进度也要归零：否则关菜单时停在半开状态，重进外观页会先闪一段展开/收起。
		popupAnimation.setValue(0F);
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks) {

		Soar instance = Soar.getInstance();
		NanoVGManager nvg = instance.getNanoVGManager();
		ColorManager colorManager = instance.getColorManager();
		AccentColor currentColor = colorManager.getCurrentColor();

		float x = this.getX();
		float width = this.getWidth();

		// Theme
		float y = this.getY();
		nvg.drawRoundedRect(x, y, width, THEME_CARD_HEIGHT, 12, ModMenuTheme.surfaceContainerLow());
		nvg.drawText(TranslateText.THEME.getText(), x + 16F, y + 13F, ModMenuTheme.onSurface(), 11.5F, Fonts.MEDIUM);

		float offsetX = 0;

		for(Theme t : Theme.values()) {

			float swatchX = x + 16F + offsetX;
			float swatchY = y + 38F;
			boolean hovered = MouseUtils.isInside(mouseX, mouseY, swatchX, swatchY, 40F, 40F);

			t.getAnimation().setAnimation(t.equals(colorManager.getTheme()) ? 1.0F : 0.0F, 16);

			nvg.drawRoundedRect(swatchX, swatchY, 40F, 40F, 10F,
					hovered ? t.getNormalBackgroundColor(255) : t.getDarkBackgroundColor(255));

			float selected = t.getAnimation().getValue();

			if(selected > 0.01F) {
				int alpha = (int) (selected * 255);
				nvg.drawGradientOutlineRoundedRect(swatchX, swatchY, 40F, 40F, 10F, 2F,
						ColorUtils.applyAlpha(currentColor.getColor1(), alpha),
						ColorUtils.applyAlpha(currentColor.getColor2(), alpha));
				nvg.drawCenteredText(Icon.CHECK, swatchX + 20F, swatchY + 11F,
						ColorUtils.applyAlpha(currentColor.getInterpolateColor(), alpha), 15, Fonts.ICON);
			}

			offsetX += 50F;
		}

		// Accent colours
		float accentY = accentCardY();
		nvg.drawRoundedRect(x, accentY, width, ACCENT_CARD_HEIGHT, 12, ModMenuTheme.surfaceContainerLow());
		nvg.drawText(TranslateText.ACCENT_COLOR.getText(), x + 16F, accentY + 13F,
				ModMenuTheme.onSurface(), 11.5F, Fonts.MEDIUM);

		float viewportX = x + 10F;
		float viewportY = accentY + 36F;
		float viewportWidth = width - 20F;
		float viewportHeight = 54F;

		int colorCount = colorManager.getColors().size();
		scroll.setMaxScroll(Math.max(0, colorCount * 44F - 4F - viewportWidth));

		if(MouseUtils.isInside(mouseX, mouseY, viewportX, viewportY, viewportWidth, viewportHeight)) {
			scroll.onScroll();
		}
		scroll.onAnimation();

		nvg.save();
		nvg.scissor(viewportX, viewportY, viewportWidth, viewportHeight);
		nvg.translate(scroll.getValue(), 0);

		offsetX = 0;

		for(AccentColor c : colorManager.getColors()) {

			float circleX = x + 16F + offsetX;
			float circleY = accentY + 44F;
			boolean hovered = MouseUtils.isInside(mouseX, mouseY, circleX + scroll.getValue(), circleY, 36F, 36F);

			c.getAnimation().setAnimation(c.equals(currentColor) ? 1.0F : 0.0F, 16);

			nvg.drawGradientRoundedRect(circleX, circleY, 36F, 36F, 18F, c.getColor1(), c.getColor2());

			float selected = c.getAnimation().getValue();

			if(selected > 0.01F) {
				nvg.drawOutlineRoundedRect(circleX - 2F, circleY - 2F, 40F, 40F, 20F, 1.4F,
						ColorUtils.applyAlpha(currentColor.getInterpolateColor(), (int) (selected * 255)));
				nvg.drawCenteredText(Icon.CHECK, circleX + 18F, circleY + 10F,
						new Color(255, 255, 255, (int) (selected * 255)), 14, Fonts.ICON);
			}else if(hovered) {
				nvg.drawOutlineRoundedRect(circleX - 2F, circleY - 2F, 40F, 40F, 20F, 1F,
						ModMenuTheme.outline());
			}

			offsetX += 44F;
		}

		nvg.restore();

		// HUD theme + HUD colour
		float hudY = hudCardY();
		ComboSetting themeSetting = GlobalSettingsMod.getInstance().getModThemeSetting();
		Option selectedTheme = themeSetting.getOption();
		AccentColor hudColor = colorManager.getHudColor();

		nvg.drawRoundedRect(x, hudY, width, HUD_CARD_HEIGHT, 12, ModMenuTheme.surfaceContainerLow());
		nvg.drawText(TranslateText.HUD_THEME.getText(), x + 16F, hudY + 13F,
				ModMenuTheme.onSurface(), 11.5F, Fonts.MEDIUM);

		float chipPadding = themeChipPadding(nvg, themeSetting);
		float chipY = hudY + CHIP_ROW_OFFSET;
		float chipX = x + 16F;

		for(Option option : themeSetting.getOptions()) {

			String label = option.getName();
			float chipWidth = themeChipWidth(nvg, label, chipPadding);
			boolean selected = option.equals(selectedTheme);
			boolean hovered = MouseUtils.isInside(mouseX, mouseY, chipX, chipY, chipWidth, CHIP_HEIGHT);

			if(selected) {
				nvg.drawGradientRoundedRect(chipX, chipY, chipWidth, CHIP_HEIGHT, CHIP_HEIGHT / 2F,
						currentColor.getColor1(), currentColor.getColor2());
				nvg.drawCenteredText(label, chipX + (chipWidth / 2F), chipY + 8F, Color.WHITE, 9F, Fonts.MEDIUM);
			}else {
				nvg.drawRoundedRect(chipX, chipY, chipWidth, CHIP_HEIGHT, CHIP_HEIGHT / 2F,
						hovered ? ModMenuTheme.surfaceContainerHigh() : ModMenuTheme.surfaceContainer());
				if(hovered) {
					nvg.drawOutlineRoundedRect(chipX, chipY, chipWidth, CHIP_HEIGHT, CHIP_HEIGHT / 2F, 1F,
							ModMenuTheme.outline());
				}
				nvg.drawCenteredText(label, chipX + (chipWidth / 2F), chipY + 8F,
						ModMenuTheme.onSurfaceVariant(), 9F, Fonts.MEDIUM);
			}

			chipX += chipWidth + CHIP_GAP;
		}

		// HUD colour row: label + gradient preview + hex, 右侧是取色器自己的色块按钮。
		float rowY = colorRowY();
		String label = TranslateText.HUD_COLOR.getText();
		float labelWidth = nvg.getTextWidth(label, 9.5F, Fonts.MEDIUM);
		Color hudBase = hudColor.getColor1();

		nvg.drawText(label, x + 16F, rowY + 9F, ModMenuTheme.onSurface(), 9.5F, Fonts.MEDIUM);

		float previewX = x + 16F + labelWidth + 12F;
		nvg.drawGradientRoundedRect(previewX, rowY + 2F, 64F, 22F, 11F, hudColor.getColor1(), hudColor.getColor2());
		nvg.drawOutlineRoundedRect(previewX, rowY + 2F, 64F, 22F, 11F, 1F, ModMenuTheme.outlineVariant());

		String hex = String.format("#%02X%02X%02X", hudBase.getRed(), hudBase.getGreen(), hudBase.getBlue());
		nvg.drawText(hex, previewX + 74F, rowY + 9F, ModMenuTheme.onSurfaceVariant(), 9F, Fonts.MEDIUM);

		CompColorPicker picker = getHudColorPicker();
		picker.setX(pickerX());
		picker.setY(pickerY());
		picker.setPopupOffsetY(PICKER_POPUP_SHIFT);

		float buttonX = pickerButtonX();
		boolean pickerHovered = picker.isOpen()
				|| MouseUtils.isInside(mouseX, mouseY, buttonX, rowY, CHIP_HEIGHT, CHIP_HEIGHT);

		nvg.drawRoundedRect(buttonX, rowY, CHIP_HEIGHT, CHIP_HEIGHT, CHIP_HEIGHT / 2F,
				pickerHovered ? ModMenuTheme.surfaceContainerHigh() : ModMenuTheme.surfaceContainer());

		if(pickerHovered) {
			nvg.drawOutlineRoundedRect(buttonX, rowY, CHIP_HEIGHT, CHIP_HEIGHT, CHIP_HEIGHT / 2F, 1F,
					ModMenuTheme.outline());
		}

		// Menu preferences: UI scale + custom avatar
		float prefY = prefCardY();
		float halfWidth = (width - 12F) / 2F;

		// UI scale
		nvg.drawRoundedRect(x, prefY, halfWidth, PREF_CARD_HEIGHT, 12, ModMenuTheme.surfaceContainerLow());
		nvg.drawText(TranslateText.UI_SCALE.getText(), x + 16F, prefY + 13F, ModMenuTheme.onSurface(), 11.5F, Fonts.MEDIUM);
		nvg.drawText(TranslateText.UI_SCALE_DESCRIPTION.getText(), x + 16F, prefY + 31F, ModMenuTheme.onSurfaceVariant(), 8.5F, Fonts.REGULAR);

		// The effective scale also depends on how much room the window offers, so a
		// large choice can be capped.  Say so instead of looking "not saved".
		float limit = getModMenu().getWindowScaleLimit();
		float requested = MenuPrefs.getInstance().getMenuScale();
		boolean capped = requested > limit + 0.001F;
		String appliedScale = Math.round(getModMenu().getDesignScale() * 100F) + "%";

		nvg.drawText(appliedScale, x + halfWidth - 16F - nvg.getTextWidth(appliedScale, 9F, Fonts.MEDIUM), prefY + 15F,
				capped ? ModMenuTheme.primary() : ModMenuTheme.onSurfaceVariant(), 9F, Fonts.MEDIUM);

		float scaleChipY = prefY + 56F;
		float scaleChipX = x + 16F;

		for(int i = 0; i < SCALE_OPTIONS.length; i++) {

			boolean applied = Math.abs(requested - SCALE_OPTIONS[i]) < 0.001F;
			boolean fits = SCALE_OPTIONS[i] <= limit + 0.001F;
			boolean hovered = MouseUtils.isInside(mouseX, mouseY, scaleChipX, scaleChipY, 48F, 26F);

			if(applied) {
				nvg.drawGradientRoundedRect(scaleChipX, scaleChipY, 48F, 26F, 13F, currentColor.getColor1(), currentColor.getColor2());
				nvg.drawCenteredText(SCALE_LABELS[i], scaleChipX + 24F, scaleChipY + 8F, Color.WHITE, 9F, Fonts.MEDIUM);

				if(!fits) {
					nvg.drawOutlineRoundedRect(scaleChipX, scaleChipY, 48F, 26F, 13F, 1F, ModMenuTheme.applyAlpha(Color.WHITE, 170));
				}
			}else {
				nvg.drawRoundedRect(scaleChipX, scaleChipY, 48F, 26F, 13F,
						ModMenuTheme.applyAlpha(ModMenuTheme.surfaceContainer(), fits ? 255 : 150));
				if(hovered) {
					nvg.drawOutlineRoundedRect(scaleChipX, scaleChipY, 48F, 26F, 13F, 1F, ModMenuTheme.outline());
				}
				nvg.drawCenteredText(SCALE_LABELS[i], scaleChipX + 24F, scaleChipY + 8F,
						ModMenuTheme.applyAlpha(ModMenuTheme.onSurfaceVariant(), fits ? 255 : 120), 9F, Fonts.MEDIUM);
			}

			scaleChipX += 54F;
		}

		if(capped) {
			String limitText = TranslateText.UI_SCALE_LIMIT.getText().replace("%s", Math.round(limit * 100F) + "%");
			nvg.drawText(limitText, x + 16F, prefY + 90F, ModMenuTheme.applyAlpha(ModMenuTheme.primary(), 200), 8F, Fonts.REGULAR);
		}

		// Custom avatar
		float avatarCardX = x + halfWidth + 12F;
		nvg.drawRoundedRect(avatarCardX, prefY, halfWidth, PREF_CARD_HEIGHT, 12, ModMenuTheme.surfaceContainerLow());
		nvg.drawText(TranslateText.CUSTOM_AVATAR.getText(), avatarCardX + 16F, prefY + 13F, ModMenuTheme.onSurface(), 11.5F, Fonts.MEDIUM);
		nvg.drawText(TranslateText.CUSTOM_AVATAR_DESCRIPTION.getText(), avatarCardX + 16F, prefY + 31F, ModMenuTheme.onSurfaceVariant(), 8.5F, Fonts.REGULAR);

		File previewFile = AvatarManager.getInstance().getCustomAvatarFile();
		Account account = instance.getAccountManager().getCurrentAccount();

		if(previewFile == null && account != null) {
			previewFile = AvatarManager.getInstance().getAvatarFile(account);
		}

		if(previewFile == null || !previewFile.exists()) {
			nvg.drawPlayerHead(new ResourceLocation("textures/entity/steve.png"), avatarCardX + 16F, prefY + 48F, 46F, 46F, 23F);
		}else {
			nvg.drawRoundedImage(previewFile, avatarCardX + 16F, prefY + 48F, 46F, 46F, 23F);
		}

		float prefButtonY = prefY + 58F;

		nvg.drawGradientRoundedRect(avatarCardX + 76F, prefButtonY, 86F, 26F, 13F, currentColor.getColor1(), currentColor.getColor2());
		nvg.drawCenteredText(TranslateText.SELECT_IMAGE.getText(), avatarCardX + 76F + 43F, prefButtonY + 8F, Color.WHITE, 9F, Fonts.MEDIUM);

		boolean clearHovered = MouseUtils.isInside(mouseX, mouseY, avatarCardX + 170F, prefButtonY, 56F, 26F);
		nvg.drawRoundedRect(avatarCardX + 170F, prefButtonY, 56F, 26F, 13F,
				clearHovered ? ModMenuTheme.surfaceContainerHigh() : ModMenuTheme.surfaceContainer());
		nvg.drawCenteredText(TranslateText.CLEAR_AVATAR.getText(), avatarCardX + 170F + 28F, prefButtonY + 8F, ModMenuTheme.onSurfaceVariant(), 9F, Fonts.MEDIUM);

		// 取色器弹层最后画：它要压在下面的偏好卡片之上，否则展开的色盘会被卡片盖掉半截。
		// 整个弹层（容器 + 色盘 + 色相条 + 透明度条）由同一个进度驱动：
		// 以弹层右上角（= 圆形按钮右边缘正下方）为锚点缩放并同时淡入淡出，
		// 不再出现「容器原地淡入、内容却从色盘中点缩成一个点」的割裂动画。
		popupAnimation.setAnimation(picker.isOpen() ? 1.0F : 0.0F, 16);

		float popupProgress = Math.max(0F, Math.min(1F, popupAnimation.getValue()));

		if(popupProgress > 0.01F) {

			float anchorX = pickerPopupX() + PICKER_POPUP_SIZE;
			float anchorY = pickerPopupY();
			// 0.78 → 1 带一点回弹：easeOutBack 在尾段略微过冲再落回 1。
			float popupScale = 0.78F + 0.22F * easeOutBack(popupProgress);

			nvg.save();
			nvg.setAlpha(popupProgress);
			nvg.scale(anchorX, anchorY, popupScale);

			nvg.drawRoundedRect(pickerPopupX(), pickerPopupY(), PICKER_POPUP_SIZE, PICKER_POPUP_SIZE, 10F,
					ModMenuTheme.surfaceContainerHigh());
			nvg.drawOutlineRoundedRect(pickerPopupX(), pickerPopupY(), PICKER_POPUP_SIZE, PICKER_POPUP_SIZE, 10F, 1F,
					ModMenuTheme.outline());
			picker.drawPopup(mouseX, mouseY, partialTicks);

			nvg.restore();
		}

		// 按钮里的小色块始终独立画，不跟弹层一起缩放。
		picker.drawSwatch();
	}

	/** 缓出回弹曲线：0→1 的途中略微冲过头再落回 1，给弹层一点弹性。 */
	private static float easeOutBack(float t) {
		float c1 = 1.70158F;
		float c3 = c1 + 1F;
		float u = t - 1F;
		return 1F + c3 * u * u * u + c1 * u * u;
	}

	@Override
	public void mouseClicked(int mouseX, int mouseY, int mouseButton) {

		if(mouseButton != 0) {
			return;
		}

		Soar instance = Soar.getInstance();
		ColorManager colorManager = instance.getColorManager();

		float x = this.getX();
		float y = this.getY();
		float width = this.getWidth();

		CompColorPicker picker = getHudColorPicker();

		// 色盘展开时先让它吃掉弹层里的点击（拖色相/拖饱和度都要靠这条转发）。
		if(picker.isOpen() && isInsidePickerPopup(mouseX, mouseY)) {
			picker.mouseClicked(mouseX, mouseY, mouseButton);
			return;
		}

		float rowY = colorRowY();

		// 取色器按钮整块都能点。不能只转给 CompColorPicker：它自己的命中区只有
		// 106*scale 处的 16*scale 小色块（约 12.8px），按钮边缘那圈点了不会展开。
		if(MouseUtils.isInside(mouseX, mouseY, pickerButtonX(), rowY, CHIP_HEIGHT, CHIP_HEIGHT)) {
			picker.setOpen(!picker.isOpen());
			return;
		}

		float offsetX = 0;

		for(Theme t : Theme.values()) {

			if(MouseUtils.isInside(mouseX, mouseY, x + 16F + offsetX, y + 38F, 40F, 40F)) {
				colorManager.setTheme(t);
			}

			offsetX += 50F;
		}

		float accentY = accentCardY();
		float viewportX = x + 10F;
		float viewportY = accentY + 36F;

		if(MouseUtils.isInside(mouseX, mouseY, viewportX, viewportY, width - 20F, 54F)) {

			offsetX = scroll.getValue();

			for(AccentColor c : colorManager.getColors()) {

				if(MouseUtils.isInside(mouseX, mouseY, x + 16F + offsetX, accentY + 44F, 36F, 36F)) {
					colorManager.setCurrentColor(c);
					break;
				}

				offsetX += 44F;
			}
		}

		// HUD 主题胶囊
		ComboSetting themeSetting = GlobalSettingsMod.getInstance().getModThemeSetting();
		NanoVGManager nvg = instance.getNanoVGManager();
		float chipPadding = themeChipPadding(nvg, themeSetting);
		float chipY = hudCardY() + CHIP_ROW_OFFSET;
		float chipX = x + 16F;

		for(Option option : themeSetting.getOptions()) {

			float chipWidth = themeChipWidth(nvg, option.getName(), chipPadding);

			if(MouseUtils.isInside(mouseX, mouseY, chipX, chipY, chipWidth, CHIP_HEIGHT)) {
				themeSetting.setOption(option);
				break;
			}

			chipX += chipWidth + CHIP_GAP;
		}

		// Menu preferences: UI scale + custom avatar
		float prefY = prefCardY();
		float halfWidth = (width - 12F) / 2F;
		float scaleChipY = prefY + 56F;
		float scaleChipX = x + 16F;

		for(int i = 0; i < SCALE_OPTIONS.length; i++) {

			if(MouseUtils.isInside(mouseX, mouseY, scaleChipX, scaleChipY, 48F, 26F)) {
				MenuPrefs.getInstance().setMenuScale(SCALE_OPTIONS[i]);
				getModMenu().refreshLayout();
				break;
			}

			scaleChipX += 54F;
		}

		float avatarCardX = x + halfWidth + 12F;
		float prefButtonY = prefY + 58F;

		if(MouseUtils.isInside(mouseX, mouseY, avatarCardX + 76F, prefButtonY, 86F, 26F)) {

			File selected = FileUtils.selectImageFile();

			if(selected != null) {
				AvatarManager.getInstance().setCustomAvatar(selected);
			}
		}

		if(MouseUtils.isInside(mouseX, mouseY, avatarCardX + 170F, prefButtonY, 56F, 26F)) {
			AvatarManager.getInstance().clearCustomAvatar();
		}

		// 点到色盘外面就收起弹层，避免它一直挡着下面的卡片。
		if(picker.isOpen()) {
			picker.setOpen(false);
		}
	}

	@Override
	public void mouseReleased(int mouseX, int mouseY, int mouseButton) {
		// 必须转发：拖色相/饱和度时 CompColorPicker 靠这里清 dragging 标记。
		if(hudColorPicker != null) {
			hudColorPicker.mouseReleased(mouseX, mouseY, mouseButton);
		}
	}

	private CompColorPicker getHudColorPicker() {

		if(hudColorPicker == null) {
			ColorSetting setting = GlobalSettingsMod.getInstance().getHudColorSetting();
			hudColorPicker = new CompColorPicker(setting);
			hudColorPicker.setScale(PICKER_SCALE);
			// 开合动画改由本场景统一驱动（容器 + 内容一起缩放淡入），取色器自己不再单独缩放。
			hudColorPicker.setExternalAnimation(true);
		}

		return hudColorPicker;
	}

	/** HUD 主题卡片的顶边。 */
	private float hudCardY() {
		return accentCardY() + ACCENT_CARD_HEIGHT + CARD_GAP;
	}

	/** Accent 色板卡片的顶边。 */
	private float accentCardY() {
		return this.getY() + THEME_CARD_HEIGHT + CARD_GAP;
	}

	/** UI 缩放 / 头像卡片的顶边。 */
	private float prefCardY() {
		return hudCardY() + HUD_CARD_HEIGHT + CARD_GAP;
	}

	/** HUD 主题色那一行的顶边。 */
	private float colorRowY() {
		return hudCardY() + COLOR_ROW_OFFSET;
	}

	/**
	 * CompColorPicker 的锚点。
	 *
	 * <p>它的 x 就是弹层内容的左边界：色块画在 {@code x + 106 * scale}，展开面板也从 x 开始。
	 * 容器左边 = 内容左边 - 内边距，所以这里直接用「容器左边 + 内边距」，
	 * 这样「容器右边缘对齐按钮右边缘」和「内容四周 8px 内边距」能同时成立。</p>
	 */
	private float pickerX() {
		return pickerPopupX() + PICKER_PADDING;
	}

	/** 同一个道理，色块在 y 方向也居中到按钮里。 */
	private float pickerY() {
		return colorRowY() + ((CHIP_HEIGHT - (16F * PICKER_SCALE)) / 2F);
	}

	private float pickerButtonX() {
		return this.getX() + this.getWidth() - 16F - CHIP_HEIGHT;
	}

	/** 弹层容器的左边界：右边缘和圆形按钮右边缘对齐。 */
	private float pickerPopupX() {
		return pickerButtonX() + CHIP_HEIGHT - PICKER_POPUP_SIZE;
	}

	/** 弹层容器的顶边：按钮下方 6px。 */
	private float pickerPopupY() {
		return colorRowY() + CHIP_HEIGHT + PICKER_POPUP_GAP;
	}

	/**
	 * 展开后的弹层命中区。
	 *
	 * <p>直接取容器矩形：色盘、色相条、透明度条和四周 8px 内边距都算弹层内，
	 * 用的是和绘制同一套 {@link #pickerPopupX()} / {@link #pickerPopupY()}。</p>
	 */
	private boolean isInsidePickerPopup(int mouseX, int mouseY) {
		return MouseUtils.isInside(mouseX, mouseY, pickerPopupX(), pickerPopupY(), PICKER_POPUP_SIZE, PICKER_POPUP_SIZE);
	}

	private float themeChipWidth(NanoVGManager nvg, String label, float padding) {
		return Math.max(44F, nvg.getTextWidth(label, 9F, Fonts.MEDIUM) + padding);
	}

	/** 一行放不下时（本地化文本很长）把胶囊内边距收窄，宁可挤一点也不折行。 */
	private float themeChipPadding(NanoVGManager nvg, ComboSetting setting) {

		float available = this.getWidth() - 32F;
		float padding = 22F;
		float total = 0F;

		for(Option option : setting.getOptions()) {
			total += themeChipWidth(nvg, option.getName(), padding) + CHIP_GAP;
		}

		if(total > available) {
			padding = 14F;
		}

		return padding;
	}
}