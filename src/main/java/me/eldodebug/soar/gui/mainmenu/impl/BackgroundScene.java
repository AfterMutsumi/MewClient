package me.eldodebug.soar.gui.mainmenu.impl;

import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.util.Locale;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.mainmenu.GuiSoarMainMenu;
import me.eldodebug.soar.gui.mainmenu.MainMenuScene;
import me.eldodebug.soar.management.color.palette.ColorPalette;
import me.eldodebug.soar.management.file.FileManager;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.language.UiText;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.Icon;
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

public class BackgroundScene extends MainMenuScene {

	private static final int SELECT_WIDTH = 240;
	private static final int OPTIONS_WIDTH = 190;
	private static final int PANEL_GAP = 12;
	private static final int PANEL_HEIGHT = 148;

	private Scroll scroll = new Scroll();
	private int draggingSlider = 0;

	public BackgroundScene(GuiSoarMainMenu parent) {
		super(parent);
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks) {
		ScaledResolution sr = new ScaledResolution(mc);
		Soar instance = Soar.getInstance();
		NanoVGManager nvg = instance.getNanoVGManager();
		BackgroundManager backgroundManager = instance.getProfileManager().getBackgroundManager();
		updateSliderDrag(mouseX, backgroundManager);
		nvg.setupAndDraw(() -> drawNanoVG(mouseX, mouseY, sr, instance, nvg, backgroundManager));
	}

	private int selectX(ScaledResolution sr) {
		int total = SELECT_WIDTH + PANEL_GAP + OPTIONS_WIDTH;
		return sr.getScaledWidth() / 2 - total / 2;
	}

	private int optionsX(ScaledResolution sr) {
		return selectX(sr) + SELECT_WIDTH + PANEL_GAP;
	}

	private int panelY(ScaledResolution sr) {
		return sr.getScaledHeight() / 2 - PANEL_HEIGHT / 2;
	}

	private float sliderNormX(float mouseX, int sx) {
		float trackW = OPTIONS_WIDTH - 32F;
		return Math.max(0F, Math.min(1F, (mouseX - (sx + 16F)) / trackW));
	}

	private void updateSliderDrag(int mouseX, BackgroundManager manager) {
		if (draggingSlider == 0) return;
		if (!Mouse.isButtonDown(0)) {
			draggingSlider = 0;
			manager.save();
			return;
		}
		ScaledResolution sr = new ScaledResolution(mc);
		float norm = sliderNormX(mouseX, optionsX(sr));
		if (draggingSlider == 1) manager.setOverlayOpacity(norm * BackgroundManager.getMaxOverlay());
		else if (draggingSlider == 2) manager.setBlurRadius(norm * BackgroundManager.getMaxBlur());
	}

	private void drawNanoVG(int mouseX, int mouseY, ScaledResolution sr, Soar instance, NanoVGManager nvg, BackgroundManager backgroundManager) {
		ColorPalette palette = instance.getColorManager().getPalette();
		Color accent = instance.getColorManager().getCurrentColor().getColor1();

		int acX = selectX(sr);
		int acY = panelY(sr);
		int offsetX = 0;
		int offsetY = 0;
		int index = 1;
		int prevIndex = 1;

		scroll.onScroll();
		scroll.onAnimation();

		// Background picker panel.
		nvg.drawRoundedRect(acX, acY, SELECT_WIDTH, PANEL_HEIGHT, 8, this.getBackgroundColor());
		nvg.drawRect(acX, acY + 24, SELECT_WIDTH, 0.8F, new Color(255, 255, 255, 45));
		nvg.drawCenteredText(TranslateText.SELECT_BACKGROUND.getText(), acX + (SELECT_WIDTH / 2), acY + 7, Color.WHITE, 13, Fonts.REGULAR);

		nvg.save();
		nvg.scissor(acX, acY + 25, SELECT_WIDTH, PANEL_HEIGHT - 25);
		nvg.translate(0, scroll.getValue());

		for (Background bg : backgroundManager.getBackgrounds()) {
			if (bg instanceof DefaultBackground) {
				DefaultBackground defBackground = (DefaultBackground) bg;
				if (bg.getId() == 999) {
					nvg.drawRoundedRect(acX + 11 + offsetX, acY + 35 + offsetY, 102.5F, 57.5F, 6, Color.BLACK);
					nvg.drawCenteredText(Icon.PLUS, acX + 10 + offsetX + (102.5F / 2), acY + 42.5F + offsetY, Color.WHITE, 26, Fonts.ICON);
				} else {
					nvg.drawRoundedImage(defBackground.getImage(), acX + 11 + offsetX, acY + 35 + offsetY, 102.5F, 57.5F, 6);
				}
			}

			if (bg instanceof CustomBackground) {
				CustomBackground cusBackground = (CustomBackground) bg;
				cusBackground.getTrashAnimation().setAnimation(MouseUtils.isInside(mouseX, mouseY, acX + 11 + offsetX, acY + 35 + offsetY + scroll.getValue(), 102.5F, 57.5F) ? 1.0F : 0.0F, 16);
				nvg.drawRoundedImage(cusBackground.getImage(), acX + 11 + offsetX, acY + 35 + offsetY, 102.5F, 57.5F, 6);
				nvg.drawText(Icon.TRASH, acX + offsetX + 100, acY + 38 + offsetY, palette.getMaterialRed((int) (cusBackground.getTrashAnimation().getValue() * 255)), 10, Fonts.ICON);
			}

			// Highlight the currently selected wallpaper.
			if (bg.equals(backgroundManager.getCurrentBackground()) && bg.getId() != 999) {
				nvg.drawOutlineRoundedRect(acX + 11 + offsetX, acY + 35 + offsetY, 102.5F, 57.5F, 6, 1.6F, new Color(252, 103, 167, 235));
			}

			nvg.drawRoundedRectVarying(acX + offsetX + 11, acY + offsetY + 76.5F, 102.5F, 16, 0, 0, 6, 6, this.getBackgroundColor());
			nvg.drawCenteredText(bg.getName(), acX + offsetX + 11 + (102.5F / 2), acY + offsetY + 80, Color.WHITE, 10, Fonts.REGULAR);

			offsetX += 115;
			if (index % 2 == 0) {
				offsetY += 70;
				offsetX = 0;
				prevIndex++;
			}
			index++;
		}
		nvg.restore();

		// Wallpaper options panel: overlay + blur.
		int ox = optionsX(sr);
		nvg.drawRoundedRect(ox, acY, OPTIONS_WIDTH, PANEL_HEIGHT, 8, this.getBackgroundColor());
		nvg.drawRect(ox, acY + 24, OPTIONS_WIDTH, 0.8F, new Color(255, 255, 255, 45));
		nvg.drawCenteredText(UiText.get("ui.bg.options", "背景设置"), ox + OPTIONS_WIDTH / 2, acY + 7, Color.WHITE, 13, Fonts.REGULAR);

		float overlayNorm = backgroundManager.getOverlayOpacity() / BackgroundManager.getMaxOverlay();
		float blurNorm = backgroundManager.getBlurRadius() / BackgroundManager.getMaxBlur();
		drawOptionRow(nvg, ox, acY + 34, UiText.get("ui.bg.overlay", "背景遮罩"),
				Math.round(backgroundManager.getOverlayOpacity() * 100F) + "%", overlayNorm, accent, mouseX, mouseY, 1);
		drawOptionRow(nvg, ox, acY + 78, UiText.get("ui.bg.blur", "模糊设置"),
				backgroundManager.getBlurRadius() <= 0.25F ? UiText.get("ui.bg.off", "关闭") : String.format(Locale.ROOT, "%.1f px", backgroundManager.getBlurRadius()),
				blurNorm, accent, mouseX, mouseY, 2);
		nvg.drawCenteredText(UiText.get("ui.bg.hint", "遮罩压暗壁纸 · 模糊只作用于背景"), ox + OPTIONS_WIDTH / 2F, acY + PANEL_HEIGHT - 16F,
				new Color(255, 255, 255, 125), 7.5F, Fonts.REGULAR);

		scroll.setMaxScroll(prevIndex == 1 ? 0 : offsetY - (70 / 1.56F) - (index % 2 == 1 ? 70 : 0));
	}

	private void drawOptionRow(NanoVGManager nvg, int ox, float labelY, String label, String value, float norm, Color accent, int mouseX, int mouseY, int id) {
		float x = ox + 16F;
		float w = OPTIONS_WIDTH - 32F;
		boolean hovered = draggingSlider == id || MouseUtils.isInside(mouseX, mouseY, x - 4F, labelY + 18F, w + 8F, 18F);
		nvg.drawText(label, x, labelY, new Color(255, 255, 255, 235), 10F, Fonts.MEDIUM);
		float valueW = nvg.getTextWidth(value, 9.5F, Fonts.MEDIUM);
		nvg.drawText(value, x + w - valueW, labelY + 0.5F, new Color(255, 255, 255, 185), 9.5F, Fonts.MEDIUM);
		float trackY = labelY + 24F;
		nvg.drawRoundedRect(x, trackY, w, 4F, 2F, new Color(255, 255, 255, 45));
		float fillW = Math.max(0F, w * norm);
		if (fillW > 0.5F) {
			nvg.drawRoundedRect(x, trackY, fillW, 4F, 2F, accent);
		}
		float knobX = x + fillW;
		float knobR = hovered ? 5.6F : 4.6F;
		nvg.drawCircle(knobX, trackY + 2F, knobR + 1.2F, new Color(13, 7, 26, 170));
		nvg.drawCircle(knobX, trackY + 2F, knobR, hovered ? Color.WHITE : new Color(250, 241, 249));
	}

	private boolean handleOptionsClick(int mouseX, int mouseY, ScaledResolution sr, BackgroundManager manager) {
		int ox = optionsX(sr);
		int oy = panelY(sr);
		if (!MouseUtils.isInside(mouseX, mouseY, ox, oy, OPTIONS_WIDTH, PANEL_HEIGHT)) return false;
		if (mouseButtonCheck(mouseX, mouseY, sr)) {
			float norm = sliderNormX(mouseX, ox);
			// Two slider zones: overlay near acY+58, blur near acY+102.
			if (MouseUtils.isInside(mouseX, mouseY, ox + 10F, oy + 52F, OPTIONS_WIDTH - 20F, 22F)) {
				draggingSlider = 1;
				manager.setOverlayOpacity(norm * BackgroundManager.getMaxOverlay());
				manager.save();
			} else if (MouseUtils.isInside(mouseX, mouseY, ox + 10F, oy + 96F, OPTIONS_WIDTH - 20F, 22F)) {
				draggingSlider = 2;
				manager.setBlurRadius(norm * BackgroundManager.getMaxBlur());
				manager.save();
			}
		}
		return true;
	}

	private boolean mouseButtonCheck(int mouseX, int mouseY, ScaledResolution sr) {
		return true;
	}

	@Override
	public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
		ScaledResolution sr = new ScaledResolution(mc);
		Soar instance = Soar.getInstance();
		FileManager fileManager = instance.getFileManager();
		BackgroundManager backgroundManager = instance.getProfileManager().getBackgroundManager();

		if (mouseButton == 0 && handleOptionsClick(mouseX, mouseY, sr, backgroundManager)) {
			return;
		}

		int acX = selectX(sr);
		int acY = panelY(sr);
		int offsetX = 0;
		int offsetY = (int) (0 + scroll.getValue());
		int index = 1;

		for (Background bg : backgroundManager.getBackgrounds()) {
			if (mouseButton == 0) {
				if (MouseUtils.isInside(mouseX, mouseY, acX + 11 + offsetX, acY + 35 + offsetY, 102.5F, 57.5F)) {
					if (bg.getId() == 999) {
						if (instance.getApi().isSpecialUser()) {
							Multithreading.runAsync(() -> {
								File file = FileUtils.selectImageFile();
								File bgCacheDir = new File(fileManager.getCacheDir(), "background");
								if (file != null && bgCacheDir.exists() && file.exists() && FileUtils.getExtension(file).equals("png")) {
									File destFile = new File(bgCacheDir, file.getName());
									try {
										FileUtils.copyFile(file, destFile);
										backgroundManager.addCustomBackground(destFile);
									} catch (IOException e) {}
								}
							});
						} else {
							instance.getNotificationManager().post(TranslateText.ERROR, TranslateText.PREMIUM_ONLY, NotificationType.ERROR);
						}
					} else {
						if (bg instanceof CustomBackground && !instance.getApi().isSpecialUser()) {
							instance.getNotificationManager().post(TranslateText.ERROR, TranslateText.PREMIUM_ONLY, NotificationType.ERROR);
							return;
						}
						backgroundManager.setCurrentBackground(bg);
					}
				}

				if (bg instanceof CustomBackground && MouseUtils.isInside(mouseX, mouseY, acX + offsetX + 98, acY + 35.5F + offsetY, 14, 14)) {
					CustomBackground cusBackground = (CustomBackground) bg;
					if (backgroundManager.getCurrentBackground().equals(cusBackground)) {
						backgroundManager.setCurrentBackground(backgroundManager.getBackgroundById(0));
					}
					backgroundManager.removeCustomBackground(cusBackground);
				}
			}

			offsetX += 115;
			if (index % 2 == 0) {
				offsetY += 70;
				offsetX = 0;
			}
			index++;
		}
	}

	@Override
	public void mouseReleased(int mouseX, int mouseY, int mouseButton) {
		if (draggingSlider != 0) {
			draggingSlider = 0;
			Soar.getInstance().getProfileManager().getBackgroundManager().save();
		}
	}

	@Override
	public void keyTyped(char typedChar, int keyCode) {
		if (keyCode == Keyboard.KEY_ESCAPE) {
			this.setCurrentScene(this.getSceneByClass(MainScene.class));
		}
	}
}
