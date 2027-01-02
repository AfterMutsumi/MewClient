package me.eldodebug.soar.gui.mainmenu.impl;

import java.awt.Color;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.mainmenu.GuiSoarMainMenu;
import me.eldodebug.soar.gui.mainmenu.MainMenuScene;
import me.eldodebug.soar.gui.style.IslandDesign;
import me.eldodebug.soar.gui.style.IslandUi;
import me.eldodebug.soar.gui.style.SpringAnim;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.Icon;
import me.eldodebug.soar.management.nanovg.font.MaterialIcons;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiSelectWorld;
import net.minecraft.client.gui.ScaledResolution;

/**
 * Main menu — compact centre column over the blurred wallpaper, laid out like the vanilla
 * title screen: centred SOAR mark above a tight stack of three menu capsules.
 */
public class MainScene extends MainMenuScene {

	private static final float DESIGN_CX = 427F, DESIGN_CY = 236F;
	// Smaller capsules than the old 176x40 to match the vanilla-like stacked menu.
	private static final float COL_W = 152F, BTN_H = 34F, BTN_GAP = 6F;
	private static final float MENU_X = 427F - COL_W * 0.5F;
	private static final float MENU_Y = 236F;
	private static final float MENU_DISC_D = 26F;
	private static final float MENU_ICON_GAP = 7F;
	private static final float MENU_TEXT_X = IslandDesign.PAD + MENU_DISC_D + MENU_ICON_GAP;
	private static final float MENU_LABEL_SIZE = 10.8F;
	// Centred brand: only the SOAR glyph, sitting a little lower than before (31-35% of the
	// screen height) like the vanilla logo above the button stack.
	private static final float LOGO_Y = 170F;
	private static final float LOGO_SIZE = 50F;
	private static final int ITEM_COUNT = 3;

	private final SpringAnim[] hoverSprings = new SpringAnim[ITEM_COUNT];
	private long lastFrameNanos;

	private final String[] labels = {
		TranslateText.SINGLEPLAYER.getText(),
		TranslateText.MULTIPLAYER.getText(),
		TranslateText.SETTINGS.getText()
	};
	private final String[] icons = { MaterialIcons.PERSON, MaterialIcons.GROUP, MaterialIcons.TUNE };

	public MainScene(GuiSoarMainMenu parent) {
		super(parent);
		for(int i = 0; i < ITEM_COUNT; i++) {
			hoverSprings[i] = new SpringAnim();
		}
	}

	@Override
	public void initScene() {
		lastFrameNanos = 0L;
		for(int i = 0; i < ITEM_COUNT; i++) {
			hoverSprings[i].snapTo(0F);
		}
	}

	/** Main menu fits its own column instead of shrinking a whole 854x480 canvas; small windows stay readable. */
	public static float uiScale(float sw, float sh) {
		float u = Math.min(1.08F, Math.min(sw / 260F, sh / 360F));
		return u <= 0.01F ? 0.01F : u;
	}

	/** Screen position of the centred SOAR glyph (shared with the loading splash so both line up). */
	public static float brandScreenY(float sw, float sh) {
		return sh * 0.5F + (LOGO_Y - DESIGN_CY) * uiScale(sw, sh);
	}

	public static float brandScreenSize(float sw, float sh) {
		return LOGO_SIZE * uiScale(sw, sh);
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks) {
		NanoVGManager nvg = Soar.getInstance().getNanoVGManager();
		nvg.setupAndDraw(() -> drawNanoVG(nvg, mouseX, mouseY));
	}

	private void drawNanoVG(NanoVGManager nvg, int mouseX, int mouseY) {
		ScaledResolution sr = new ScaledResolution(mc);
		float sw = sr.getScaledWidth();
		float sh = sr.getScaledHeight();

		// The startup splash-fade is drawn by GuiSoarMainMenu on top; the menu itself is static
		// (hover springs only).
		long now = System.nanoTime();
		float dt = lastFrameNanos == 0L ? 0.016F : Math.min(0.1F, Math.max(0.00001F, (now - lastFrameNanos) / 1000000000F));
		lastFrameNanos = now;

		float u = uiScale(sw, sh);

		// only a light dim; the wallpaper stays bright and soft behind everything
		nvg.drawRect(0F, 0F, sw, sh, new Color(4, 5, 8, 34));

		nvg.save();
		nvg.translate(sw * 0.5F, sh * 0.5F);
		nvg.scale(0F, 0F, u);
		nvg.translate(-DESIGN_CX, -DESIGN_CY);
		float mx = (mouseX - sw * 0.5F) / u + DESIGN_CX;
		float my = (mouseY - sh * 0.5F) / u + DESIGN_CY;

		// Centred brand: only the enlarged SOAR glyph.
		IslandUi.textCentered(nvg, Icon.SOAR, 427F, LOGO_Y, Color.WHITE, LOGO_SIZE, Fonts.ICON);

		for(int i = 0; i < ITEM_COUNT; i++) {
			float rowY = MENU_Y + i * (BTN_H + BTN_GAP);
			boolean hover = mx >= MENU_X && mx <= MENU_X + COL_W && my >= rowY && my <= rowY + BTN_H;
			hoverSprings[i].update(hover ? 1F : 0F, 200F, 21F, dt);
			float hov = IslandUi.clamp01(hoverSprings[i].value);
			// hover widens the pill by about 2u per side; near-critical spring, no bounce
			float grow = hov * 2F;
			float x = MENU_X - grow;
			float w = COL_W + grow * 2F;
			float h = BTN_H;
			float radius = Math.min(IslandDesign.RADIUS, h * 0.5F);
			float cy = rowY + h * 0.5F;

			// Vanilla island material: flat dark fill + soft shadow, repeated hover layer,
			// white ink and a white-58->26 icon disc.
			IslandDesign.capsule(nvg, x, rowY, w, h, radius, hov, 1F);
			IslandDesign.iconDisc(nvg, x + IslandDesign.PAD + MENU_DISC_D * 0.5F, cy,
					MENU_DISC_D, icons[i], Fonts.MATERIAL, 0F, 1F);
			String fitted = IslandUi.fit(nvg, labels[i], MENU_LABEL_SIZE, Fonts.DEMIBOLD, w - MENU_TEXT_X - IslandDesign.PAD);
			IslandUi.text(nvg, fitted, x + MENU_TEXT_X, cy, IslandUi.INK, MENU_LABEL_SIZE, Fonts.DEMIBOLD);
		}

		nvg.restore();
	}

	@Override
	public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
		if(mouseButton != 0) return;
		ScaledResolution sr = new ScaledResolution(mc);
		float sw = sr.getScaledWidth();
		float sh = sr.getScaledHeight();
		float u = uiScale(sw, sh);
		if(u <= 0.01F) return;
		float mx = (mouseX - sw * 0.5F) / u + DESIGN_CX;
		float my = (mouseY - sh * 0.5F) / u + DESIGN_CY;
		for(int i = 0; i < ITEM_COUNT; i++) {
			float rowY = MENU_Y + i * (BTN_H + BTN_GAP);
			if(mx >= MENU_X && mx <= MENU_X + COL_W && my >= rowY && my <= rowY + BTN_H) {
				if(i == 0) {
					mc.displayGuiScreen(new GuiSelectWorld(this.getParent()));
				}else if(i == 1) {
					mc.displayGuiScreen(new GuiMultiplayer(this.getParent()));
				}else {
					mc.displayGuiScreen(new GuiOptions(this.getParent(), mc.gameSettings));
				}
				return;
			}
		}
	}
}