package me.eldodebug.soar.gui.mainmenu.impl;

import java.awt.Color;
import java.util.ArrayList;

import org.lwjgl.input.Keyboard;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.mainmenu.GuiSoarMainMenu;
import me.eldodebug.soar.gui.mainmenu.MainMenuScene;
import me.eldodebug.soar.gui.style.IslandUi;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.MaterialIcons;
import net.minecraft.client.gui.ScaledResolution;

public class ShopScene extends MainMenuScene {

	private ArrayList<TranslateText> premiumFeatures = new ArrayList<TranslateText>();
	private TranslateText premiumInfo;
	
	public ShopScene(GuiSoarMainMenu parent) {
		super(parent);
		
		premiumFeatures.add(TranslateText.SPECIAL_BADGE);
		premiumFeatures.add(TranslateText.SPECIAL_CAPE);
		premiumFeatures.add(TranslateText.CUSTOM_CAPE);
		premiumInfo = TranslateText.PURCHASE;
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks) {
		
		ScaledResolution sr = new ScaledResolution(mc);
		
		Soar instance = Soar.getInstance();
		NanoVGManager nvg = instance.getNanoVGManager();
		
		nvg.setupAndDraw(() -> drawNanoVG(mouseX, mouseY, sr, instance, nvg));
	}
	
	private void drawNanoVG(int mouseX, int mouseY, ScaledResolution sr, Soar instance, NanoVGManager nvg) {

		int acWidth = 220;
		int acHeight = 190;
		int acX = sr.getScaledWidth() / 2 - (acWidth / 2);
		int acY = sr.getScaledHeight() / 2 - (acHeight / 2);
		Color accent = IslandUi.accent();

		IslandUi.panel(nvg, acX, acY, acWidth, acHeight, 8F, 1F);
		IslandUi.textCentered(nvg, TranslateText.PRICING_PLANS.getText(), acX + acWidth * 0.5F, acY + 15F, IslandUi.INK, 9.6F, Fonts.DEMIBOLD);
		IslandUi.textCentered(nvg, IslandUi.fit(nvg, TranslateText.PRICING_PLANS_DESCRIPTION.getText(), 6.6F, Fonts.REGULAR, acWidth - 28F), acX + acWidth * 0.5F, acY + 30F, IslandUi.DIM, 6.6F, Fonts.REGULAR);

		int leftX = acX + 20, rightX = acX + acWidth - 82 - 20, cardY = acY + 44, cardH = 132;
		// premium card: dark plate with one quiet accent edge
		nvg.drawVerticalGradientRoundedRect(leftX, cardY, 82F, cardH, 7F, new Color(255, 255, 255, 14), new Color(255, 255, 255, 4));
		nvg.drawOutlineRoundedRect(leftX + 0.5F, cardY + 0.5F, 81F, cardH - 1F, 7F, 1F, IslandUi.withAlpha(accent, 140));
		IslandUi.glyph(nvg, MaterialIcons.STAR, leftX + 41F, cardY + 18F, accent, 12F);
		IslandUi.textCentered(nvg, TranslateText.PREMIUM.getText(), leftX + 41F, cardY + 35F, IslandUi.INK, 8.6F, Fonts.DEMIBOLD);
		IslandUi.textCentered(nvg, "15$ / " + TranslateText.LIFETIME.getText(), leftX + 41F, cardY + 48F, IslandUi.DIM, 6.4F, Fonts.REGULAR);
		nvg.drawRoundedRect(leftX + 14F, cardY + 58F, 54F, 0.8F, 0.4F, new Color(255, 255, 255, 24));

		float featureY = cardY + 70F;
		for(TranslateText t : premiumFeatures) {
			IslandUi.glyph(nvg, MaterialIcons.CHECK_CIRCLE, leftX + 21F, featureY, accent, 7F);
			IslandUi.text(nvg, IslandUi.fit(nvg, t.getText(), 6.4F, Fonts.REGULAR, 50F), leftX + 28F, featureY, IslandUi.DIM, 6.4F, Fonts.REGULAR);
			featureY += 11.4F;
		}
		IslandUi.primaryButton(nvg, leftX + 6F, cardY + cardH - 25F, 70F, 18F, 0F, true, 1F);
		IslandUi.textCentered(nvg, IslandUi.fit(nvg, premiumInfo.getText(), 7.2F, Fonts.DEMIBOLD, 62F), leftX + 41F, cardY + cardH - 16F, IslandUi.primaryInk(true), 7.2F, Fonts.DEMIBOLD);

		// coming-soon card
		nvg.drawVerticalGradientRoundedRect(rightX, cardY, 82F, cardH, 7F, new Color(255, 255, 255, 8), new Color(255, 255, 255, 2));
		nvg.drawOutlineRoundedRect(rightX + 0.5F, cardY + 0.5F, 81F, cardH - 1F, 7F, 1F, new Color(255, 255, 255, 22));
		IslandUi.glyph(nvg, MaterialIcons.ROCKET, rightX + 41F, cardY + 18F, IslandUi.MUTED, 12F);
		IslandUi.textCentered(nvg, TranslateText.SOON.getText(), rightX + 41F, cardY + 35F, IslandUi.DIM, 8.6F, Fonts.DEMIBOLD);
		IslandUi.textCentered(nvg, "??$ / " + TranslateText.MONTH.getText(), rightX + 41F, cardY + 48F, IslandUi.MUTED, 6.4F, Fonts.REGULAR);
		nvg.drawRoundedRect(rightX + 14F, cardY + 58F, 54F, 0.8F, 0.4F, new Color(255, 255, 255, 18));
		IslandUi.glyph(nvg, MaterialIcons.SCHEDULE, rightX + 41F, cardY + 88F, IslandUi.MUTED, 13F);
		IslandUi.textCentered(nvg, TranslateText.SOON.getText(), rightX + 41F, cardY + 103F, IslandUi.MUTED, 6.4F, Fonts.REGULAR);
		IslandUi.softButton(nvg, rightX + 6F, cardY + cardH - 25F, 70F, 18F, 0F, false, 1F);
		IslandUi.textCentered(nvg, IslandUi.fit(nvg, TranslateText.SOON.getText(), 7.2F, Fonts.DEMIBOLD, 62F), rightX + 41F, cardY + cardH - 16F, IslandUi.MUTED, 7.2F, Fonts.DEMIBOLD);
	}

	@Override
	public void mouseClicked(int mouseX, int mouseY, int mouseButton) {}
	
	@Override
	public void keyTyped(char typedChar, int keyCode) {
		
		if(keyCode == Keyboard.KEY_ESCAPE) {
			this.setCurrentScene(this.getSceneByClass(MainScene.class));
		}
	}
}
