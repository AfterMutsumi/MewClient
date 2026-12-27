package me.eldodebug.soar.management.language;

import me.eldodebug.soar.Soar;

/** Small lookup helper for UI strings that are not represented by a TranslateText enum constant. */
public final class UiText {

	private UiText() {}

	public static String get(String key, String fallback) {
		try {
			String value = Soar.getInstance().getLanguageManager().get(key);
			if(value != null && !value.isEmpty()) {
				return value;
			}
		} catch(Throwable ignored) {}
		return fallback;
	}
}
