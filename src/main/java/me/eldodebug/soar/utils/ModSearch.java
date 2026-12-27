package me.eldodebug.soar.utils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.management.mods.Mod;
import me.eldodebug.soar.management.mods.settings.Setting;

/**
 * 模组「大意搜索」：不只看名字，还把悬停 1 秒显示的说明（注释）、设置项、
 * 英文翻译键和常见同义说法一起纳入匹配，按相关度打分排序。
 */
public final class ModSearch {

	private static final String[][] SYNONYMS = {
			{ "自动疾跑", "疾跑", "奔跑", "跑步", "冲刺", "sprint", "togglesprint", "autosprint" },
			{ "自动潜行", "潜行", "蹲下", "sneak", "togglesneak", "autosneak" },
			{ "帧率", "帧数", "fps", "流畅", "掉帧" },
			{ "夜视", "全亮", "亮度", "fullbright", "bright", "nightvision" },
			{ "血量", "生命", "血条", "生命值", "health", "hp" },
			{ "攻击距离", "攻击范围", "距离", "reach", "range" },
			{ "碰撞箱", "hitbox", "碰撞", "判定箱" },
			{ "按键", "键位", "keystrokes", "cps", "点击速度", "点击次数", "手速" },
			{ "缩放", "放大", "远望", "zoom", "fov", "视场角", "视野" },
			{ "坐标", "位置", "xyz", "coords", "坐标显示" },
			{ "时钟", "时间", "time", "clock", "watch" },
			{ "药水", "效果", "potion", "status" },
			{ "护甲", "盔甲", "装备", "耐久", "armor" },
			{ "聊天", "消息", "chat", "translate", "翻译" },
			{ "天气", "weather", "下雨", "晴天" },
			{ "伤害", "受伤", "抖动", "震动", "damage", "shake" },
			{ "名字", "名牌", "名称", "昵称", "name", "nametag", "nametags" },
			{ "速度", "speed", "speedometer" },
			{ "连击", "combo", "击杀", "kill" },
			{ "截图", "截屏", "screenshot" },
			{ "音乐", "歌曲", "music", "song", "播放器", "dango" },
			{ "主手", "副手", "左手", "右手", "手持", "mainhand", "hand" },
			{ "模糊", "磨砂", "blur", "menublur", "frost" },
			{ "轨迹", "拖尾", "足迹", "trail", "path", "breadcrumb", "breadcrumbs" },
			{ "攻击", "战斗", "attack", "combat", "pvp" },
			{ "物品", "背包", "格子", "item", "inventory", "slot" },
			{ "皮肤", "披风", "skin", "cape" },
			{ "动画", "挥动", "动作", "animation", "swing", "bend" },
			{ "音效", "声音", "sound", "audio", "volume" },
			{ "延迟", "卡顿", "ping", "网络", "lag" },
			{ "服务器", "ip", "server", "地址" },
			{ "准星", "crosshair", "瞄准" },
			{ "方块", "block", "info" },
			{ "色彩", "颜色", "饱和度", "color", "saturation" },
	};

	private ModSearch() {}

	private static String norm(String s) {
		return s == null ? "" : s.toLowerCase(Locale.ROOT).trim();
	}

	private static String compact(String s) {
		StringBuilder b = new StringBuilder();
		for(int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if(Character.isLetterOrDigit(c)) b.append(c);
		}
		return b.toString();
	}

	private static String keyWords(String key) {
		if(key == null || key.isEmpty()) return "";
		String b = key;
		if(b.startsWith("text.")) b = b.substring(5);
		if(b.endsWith(".description")) b = b.substring(0, b.length() - 12);
		else if(b.endsWith(".name")) b = b.substring(0, b.length() - 5);
		return b.replace('.', ' ').replace('_', ' ');
	}

	private static int lev(String a, String b) {
		int n = a.length(), m = b.length();
		if(n == 0) return m;
		if(m == 0) return n;
		int[] prev = new int[m + 1], cur = new int[m + 1];
		for(int j = 0; j <= m; j++) prev[j] = j;
		for(int i = 1; i <= n; i++) {
			cur[0] = i;
			for(int j = 1; j <= m; j++) {
				int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
				cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
			}
			int[] t = prev; prev = cur; cur = t;
		}
		return prev[m];
	}

	private static float editSim(String a, String b) {
		int max = Math.max(a.length(), b.length());
		if(max == 0) return 0F;
		return 1F - (float) lev(a, b) / max;
	}

	private static float bigrams(String a, String b) {
		if(a.length() < 2 || b.length() < 2) return 0F;
		Set<String> sa = new LinkedHashSet<String>();
		for(int i = 0; i < a.length() - 1; i++) sa.add(a.substring(i, i + 2));
		int hit = 0, total = 0;
		for(int i = 0; i < b.length() - 1; i++) {
			total++;
			if(sa.contains(b.substring(i, i + 2))) hit++;
		}
		if(total == 0 || sa.isEmpty()) return 0F;
		return (2F * hit) / (sa.size() + total);
	}

	private static List<String> tokens(String raw) {
		List<String> out = new ArrayList<String>();
		for(String t : raw.split("[\\s\\p{Punct}，。、；：！？（）【】《》·]+")) {
			if(!t.isEmpty()) out.add(t);
		}
		return out;
	}

	public static float score(Mod m, String rawQuery) {
		String q = norm(rawQuery);
		String cq = compact(q);
		if(cq.isEmpty()) return 0F;
		String name = norm(m.getName());
		String desc = norm(m.getDescription());
		String nameC = compact(name);
		String descC = compact(desc);
		StringBuilder keyRaw = new StringBuilder();
		keyRaw.append(keyWords(m.getNameKey())).append(' ').append(keyWords(m.getDescriptionKey()));
		try {
			ArrayList<Setting> settings = Soar.getInstance().getModManager().getSettingsByMod(m);
			if(settings != null) {
				for(Setting s : settings) {
					if(s.getName() != null) keyRaw.append(' ').append(norm(s.getName()));
					keyRaw.append(' ').append(keyWords(s.getNameKey()));
				}
			}
		} catch(Throwable ignored) {}
		String keyC = compact(keyRaw.toString());

		float score = 0F;
		// 名称层级
		if(nameC.equals(cq)) score += 3000F;
		else if(nameC.startsWith(cq)) score += 1600F;
		else if(nameC.contains(cq)) score += 1100F;
		if(descC.contains(cq)) score += 520F;
		if(keyC.contains(cq)) score += 430F;

		// 查询展开：原文 + 空格分词 + 同义概念
		Set<String> terms = new LinkedHashSet<String>();
		terms.add(cq);
		for(String t : tokens(q)) terms.add(compact(t));
		for(String[] group : SYNONYMS) {
			boolean match = false;
			for(String s : group) {
				if(s.length() >= 1 && (cq.contains(s) || s.contains(cq))) { match = true; break; }
			}
			if(match) for(String s : group) terms.add(compact(s));
		}
		for(String term : terms) {
			if(term.isEmpty()) continue;
			float w = term.equals(cq) ? 1F : 0.62F;
			if(nameC.contains(term)) score += (nameC.equals(term) ? 900F : 230F) * w;
			if(descC.contains(term)) score += 95F * w;
			if(keyC.contains(term)) score += 72F * w;
		}

		// 近似/错字：按整名与分词比较编辑距离，再看字符二元组重合
		if(cq.length() >= 2) {
			if(nameC.length() >= 2) {
				float e = editSim(cq, nameC);
				if(e >= 0.5F) score += 260F * e;
			}
			float bestTok = 0F;
			List<String> cand = new ArrayList<String>();
			cand.addAll(tokens(name));
			cand.addAll(tokens(desc));
			cand.addAll(tokens(keyRaw.toString()));
			for(String t : cand) {
				if(t.length() < 2 || t.length() > 26) continue;
				float e = editSim(cq, t);
				if(e > bestTok) bestTok = e;
			}
			if(bestTok >= 0.55F) score += 230F * bestTok;
			if(descC.length() >= 2) {
				float bg = bigrams(cq, descC);
				if(bg >= 0.24F) score += 130F * bg;
			}
			if(nameC.length() >= 2) {
				float bg = bigrams(cq, nameC);
				if(bg >= 0.24F) score += 150F * bg;
			}
		}
		return score;
	}
}
