package me.eldodebug.soar.management.mods.impl;

import java.util.ArrayList;
import java.util.Arrays;

import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.mods.Mod;
import me.eldodebug.soar.management.mods.ModCategory;
import me.eldodebug.soar.management.mods.settings.impl.ComboSetting;
import me.eldodebug.soar.management.mods.settings.impl.combo.Option;

/**
 * 强制左右手（1.8.9 移植版）。
 * 1.8.9 没有原版主手 API，这里用第一人称镜像实现「左手」：选中左侧时在
 * ItemRenderer.renderItemInFirstPerson 外做水平镜像，右手渲染结果整体翻到左边。
 */
public class ForceMainHandMod extends Mod {

	private static ForceMainHandMod instance;

	private ComboSetting handSetting = new ComboSetting(TranslateText.FORCE_MAIN_HAND, this, TranslateText.RIGHT,
			new ArrayList<Option>(Arrays.asList(new Option(TranslateText.LEFT), new Option(TranslateText.RIGHT))));

	public ForceMainHandMod() {
		super(TranslateText.FORCE_MAIN_HAND, TranslateText.FORCE_MAIN_HAND_DESCRIPTION, ModCategory.PLAYER);
		instance = this;
	}

	public static ForceMainHandMod getInstance() {
		return instance;
	}

	public boolean isRightHand() {
		return handSetting.getOption() == null || TranslateText.RIGHT.getKey().equals(handSetting.getOption().getNameKey());
	}

	public ComboSetting getHandSetting() {
		return handSetting;
	}
}
