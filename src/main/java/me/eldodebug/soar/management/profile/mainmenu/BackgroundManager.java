package me.eldodebug.soar.management.profile.mainmenu;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.management.file.FileManager;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.profile.mainmenu.impl.Background;
import me.eldodebug.soar.management.profile.mainmenu.impl.CustomBackground;
import me.eldodebug.soar.management.profile.mainmenu.impl.DefaultBackground;
import me.eldodebug.soar.utils.JsonUtils;
import me.eldodebug.soar.utils.file.FileUtils;
import net.minecraft.util.ResourceLocation;

public class BackgroundManager {

	private static final int ADD_BACKGROUND_ID = 999;
	private static final int DEFAULT_BACKGROUND_COUNT = 3;
	private static final Charset GBK = Charset.forName("GBK");

	private CopyOnWriteArrayList<Background> backgrounds = new CopyOnWriteArrayList<Background>();
	// 删除记录按文件名保存：只有磁盘删除失败时才留到下次启动重试
	private CopyOnWriteArrayList<String> removedImageNames = new CopyOnWriteArrayList<String>();
	// 被删掉的自带壁纸 id，启动时不再加入列表
	private CopyOnWriteArrayList<Integer> removedDefaultIds = new CopyOnWriteArrayList<Integer>();
	private Background currentBackground;
	private float overlayOpacity = 0.0F;
	private float blurRadius = 0.0F;
	private static final float MAX_OVERLAY = 0.85F;
	private static final float MAX_BLUR = 14.0F;

	public BackgroundManager() {

		FileManager fileManager = Soar.getInstance().getFileManager();
		File bgCacheDir = new File(fileManager.getCacheDir(), "background");

		if(!bgCacheDir.exists()) {
			fileManager.createDir(bgCacheDir);
		}

		File dataJson = new File(bgCacheDir, "Data.json");

		if(!dataJson.exists()) {
			fileManager.createFile(dataJson);
		}

		removedImageNames.addAll(load());

		for(int id = 0; id < DEFAULT_BACKGROUND_COUNT; id++) {
			if(!removedDefaultIds.contains(Integer.valueOf(id))) {
				backgrounds.add(createDefaultBackground(id));
			}
		}

		backgrounds.add(createAddBackground());

		boolean dirty = false;

		File[] cachedFiles = bgCacheDir.listFiles();
		for(File f : (cachedFiles != null ? cachedFiles : new File[0])) {
			if(f.isFile() && FileUtils.isImageFile(f.getName().toLowerCase(Locale.ROOT))) {
				if(isRemovedName(f.getName())) {
					if(deleteFile(f)) {
						removeRemovedName(f.getName());
						dirty = true;
					}
				}else {
					addCustomBackground(f);
				}
			}
		}

		// 记录里的文件已经不在了，顺手清掉，避免 Remove Images 越攒越多
		for(String name : new ArrayList<String>(removedImageNames)) {
			if(!new File(bgCacheDir, name).isFile()) {
				removeRemovedName(name);
				dirty = true;
			}
		}

		if(dirty) {
			save();
		}

		currentBackground = getBackgroundById(0);
	}

	public ArrayList<String> load() {

		FileManager fileManager = Soar.getInstance().getFileManager();
		File bgCacheDir = new File(fileManager.getCacheDir(), "background");
		File dataJson = new File(bgCacheDir, "Data.json");
		ArrayList<String> output = new ArrayList<String>();

		JsonObject jsonObject = readDataJson(dataJson, bgCacheDir);

		if(jsonObject != null) {

			if(jsonObject.has("OverlayOpacity")) {
				try { overlayOpacity = Math.max(0F, Math.min(MAX_OVERLAY, jsonObject.get("OverlayOpacity").getAsFloat())); } catch(Exception ignored) {}
			}
			if(jsonObject.has("BlurRadius")) {
				try { blurRadius = Math.max(0F, Math.min(MAX_BLUR, jsonObject.get("BlurRadius").getAsFloat())); } catch(Exception ignored) {}
			}

			JsonArray jsonArray = JsonUtils.getArrayProperty(jsonObject, "Remove Images");

			for(JsonElement jsonElement : jsonArray) {

				if(!jsonElement.isJsonObject()) {
					continue;
				}

				String name = JsonUtils.getStringProperty(jsonElement.getAsJsonObject(), "Image", "");

				if(!name.isEmpty() && !"null".equals(name)) {
					output.add(name);
				}
			}

			// 旧文件没有这个字段时 getArrayProperty 返回空数组，等于没删过自带壁纸
			JsonArray defaultArray = JsonUtils.getArrayProperty(jsonObject, "Remove Defaults");

			for(JsonElement jsonElement : defaultArray) {

				try {
					int id = jsonElement.getAsInt();
					if(id >= 0 && id < ADD_BACKGROUND_ID && !removedDefaultIds.contains(Integer.valueOf(id))) {
						removedDefaultIds.add(Integer.valueOf(id));
					}
				} catch(Exception ignored) {}
			}
		}

		return output;
	}

	/**
	 * 读取 Data.json。文件一律按 UTF-8 写；旧版本用平台默认编码（中文系统为 GBK）写过，
	 * 所以先按 UTF-8 解析，解析失败或记录里的文件名在磁盘上对不上时再按 GBK 解析一次。
	 */
	private JsonObject readDataJson(File dataJson, File bgCacheDir) {

		if(dataJson == null || !dataJson.isFile()) {
			return null;
		}

		byte[] bytes;

		try {
			bytes = Files.readAllBytes(dataJson.toPath());
		} catch(Exception e) {
			return null;
		}

		if(bytes.length == 0) {
			return null;
		}

		JsonObject utf8Object = parseJson(decodeStrict(bytes, StandardCharsets.UTF_8));
		JsonObject gbkObject = parseJson(decodeStrict(bytes, GBK));

		if(utf8Object == null) {
			return gbkObject;
		}
		if(gbkObject == null) {
			return utf8Object;
		}

		return countMatchingFiles(gbkObject, bgCacheDir) > countMatchingFiles(utf8Object, bgCacheDir) ? gbkObject : utf8Object;
	}

	private static String decodeStrict(byte[] bytes, Charset charset) {

		try {
			return charset.newDecoder()
					.onMalformedInput(CodingErrorAction.REPORT)
					.onUnmappableCharacter(CodingErrorAction.REPORT)
					.decode(ByteBuffer.wrap(bytes))
					.toString();
		} catch(CharacterCodingException e) {
			return null;
		}
	}

	private static JsonObject parseJson(String text) {

		if(text == null || text.trim().isEmpty()) {
			return null;
		}

		try {
			return new Gson().fromJson(text, JsonObject.class);
		} catch(Exception e) {
			return null;
		}
	}

	private static int countMatchingFiles(JsonObject jsonObject, File bgCacheDir) {

		int count = 0;

		for(JsonElement jsonElement : JsonUtils.getArrayProperty(jsonObject, "Remove Images")) {

			if(!jsonElement.isJsonObject()) {
				continue;
			}

			String name = JsonUtils.getStringProperty(jsonElement.getAsJsonObject(), "Image", "");

			if(!name.isEmpty() && new File(bgCacheDir, name).isFile()) {
				count++;
			}
		}

		return count;
	}

	public void save() {

		FileManager fileManager = Soar.getInstance().getFileManager();
		File bgCacheDir = new File(fileManager.getCacheDir(), "background");
		File dataJson = new File(bgCacheDir, "Data.json");

		if(!bgCacheDir.exists()) {
			fileManager.createDir(bgCacheDir);
		}

		try (Writer writer = new OutputStreamWriter(new FileOutputStream(dataJson), StandardCharsets.UTF_8)) {

			JsonObject jsonObject = new JsonObject();
			JsonArray jsonArray = new JsonArray();
			Gson gson = new Gson();

			for(String name : removedImageNames) {

				JsonObject innerJsonObject = new JsonObject();

				innerJsonObject.addProperty("Image", name);

				jsonArray.add(innerJsonObject);
			}

			JsonArray defaultArray = new JsonArray();

			for(Integer id : removedDefaultIds) {
				defaultArray.add(new JsonPrimitive(id.intValue()));
			}

			jsonObject.add("Remove Images", jsonArray);
			jsonObject.add("Remove Defaults", defaultArray);
			jsonObject.addProperty("OverlayOpacity", overlayOpacity);
			jsonObject.addProperty("BlurRadius", blurRadius);

			gson.toJson(jsonObject, writer);

		} catch(Exception e) {}
	}

	private static DefaultBackground createDefaultBackground(int id) {

		switch(id) {
		case 0:
			return new DefaultBackground(0, TranslateText.FOX, new ResourceLocation("soar/mainmenu/background.png"));
		case 1:
			return new DefaultBackground(1, TranslateText.NIGHT, new ResourceLocation("soar/mainmenu/background-night.png"));
		case 2:
			return new DefaultBackground(2, TranslateText.DOLPHIN, new ResourceLocation("soar/mainmenu/background-dolphin.png"));
		default:
			return null;
		}
	}

	private static DefaultBackground createAddBackground() {
		return new DefaultBackground(ADD_BACKGROUND_ID, TranslateText.ADD, null);
	}

	public CopyOnWriteArrayList<Background> getBackgrounds() {
		return backgrounds;
	}

	public Background getBackgroundById(int id) {

		for(Background bg : backgrounds) {
			if(bg.getId() == id) {
				return bg;
			}
		}

		// 原来的兜底是再查一次 id 0，id 0 被删掉时会无限递归；改成退回第一张还在的壁纸。
		Background fallback = firstExistingBackground();

		if(fallback != null) {
			return fallback;
		}

		// 一张都不剩：恢复默认那张，并把 0 从删除记录里移除。
		restoreDefaultZero();

		for(Background bg : backgrounds) {
			if(bg.getId() == 0) {
				return bg;
			}
		}

		return backgrounds.isEmpty() ? null : backgrounds.get(0);
	}

	/** 列表里第一张真正能用的壁纸（999 是「+」瓦片，不算壁纸）。 */
	private Background firstExistingBackground() {

		for(Background bg : backgrounds) {
			if(bg.getId() != ADD_BACKGROUND_ID) {
				return bg;
			}
		}

		return null;
	}

	private boolean containsBackgroundId(int id) {

		for(Background bg : backgrounds) {
			if(bg.getId() == id) {
				return true;
			}
		}

		return false;
	}

	private void restoreDefaultZero() {

		removedDefaultIds.remove(Integer.valueOf(0));

		if(!containsBackgroundId(0)) {
			backgrounds.add(0, createDefaultBackground(0));
		}

		save();
	}

	public int getMaxId() {

		int maxId = 0;

		for(Background bg : backgrounds) {
			if(bg.getId() != ADD_BACKGROUND_ID && bg.getId() > maxId) {
				maxId = bg.getId();
			}
		}

		return maxId;
	}

	public void addCustomBackground(File image) {

		int maxId = getMaxId();
		int index = backgrounds.size();

		for(int i = 0; i < backgrounds.size(); i++) {
			if(backgrounds.get(i).getId() == ADD_BACKGROUND_ID) {
				index = i;
				break;
			}
		}

		String name = image.getName();
		int dot = name.lastIndexOf('.');
		backgrounds.add(index, new CustomBackground(maxId + 1, dot > 0 ? name.substring(0, dot) : name, image));
	}

	public void removeCustomBackground(CustomBackground cusBackground) {

		if(cusBackground == null) {
			return;
		}

		NanoVGManager nvg = Soar.getInstance().getNanoVGManager();

		nvg.getAssetManager().removeImage(nvg.getContext(), cusBackground.getImage());
		backgrounds.remove(cusBackground);

		File image = cusBackground.getImage();

		// 立即删盘：删成功就不留记录，删不掉才留到下次启动再试。
		if(deleteFile(image)) {
			removeRemovedName(image != null ? image.getName() : null);
		} else if(image != null) {
			addRemovedName(image.getName());
		}

		if(currentBackground == cusBackground) {
			currentBackground = getBackgroundById(0);
		}

		save();
	}

	public void removeDefaultBackground(DefaultBackground defaultBackground) {

		if(defaultBackground == null || defaultBackground.getId() == ADD_BACKGROUND_ID) {
			return;
		}

		boolean wasCurrent = currentBackground == defaultBackground;

		backgrounds.remove(defaultBackground);

		if(!removedDefaultIds.contains(Integer.valueOf(defaultBackground.getId()))) {
			removedDefaultIds.add(Integer.valueOf(defaultBackground.getId()));
		}

		if(wasCurrent) {
			currentBackground = getBackgroundById(0);
		}

		save();
	}

	/** 优先 java.nio.file.Files，失败再退回 File.delete()；返回文件是否已经不在了。 */
	private static boolean deleteFile(File file) {

		if(file == null) {
			return false;
		}

		try {
			Files.deleteIfExists(file.toPath());
			return true;
		} catch(Exception ignored) {}

		try {
			return file.delete() || !file.exists();
		} catch(Exception ignored) {
			return false;
		}
	}

	/** 文件名比较统一忽略大小写（Windows 不区分大小写）。 */
	private boolean isRemovedName(String name) {

		if(name == null) {
			return false;
		}

		for(String removed : removedImageNames) {
			if(removed.equalsIgnoreCase(name)) {
				return true;
			}
		}

		return false;
	}

	private void addRemovedName(String name) {

		if(name != null && !isRemovedName(name)) {
			removedImageNames.add(name);
		}
	}

	private void removeRemovedName(String name) {

		if(name == null) {
			return;
		}

		removedImageNames.removeIf(removed -> removed.equalsIgnoreCase(name));
	}

	public float getOverlayOpacity() { return overlayOpacity; }

	public float getOverlayAlpha() { return overlayOpacity * 255.0F; }

	public void setOverlayOpacity(float value) {
		this.overlayOpacity = Math.max(0F, Math.min(MAX_OVERLAY, value));
	}

	public float getBlurRadius() { return blurRadius; }

	public void setBlurRadius(float value) {
		this.blurRadius = Math.max(0F, Math.min(MAX_BLUR, value));
	}

	public static float getMaxOverlay() { return MAX_OVERLAY; }
	public static float getMaxBlur() { return MAX_BLUR; }

	public Background getBackgroundByFile(String fileName) {
		if(fileName == null || fileName.isEmpty()) return null;
		for(Background bg : backgrounds) {
			if(bg instanceof CustomBackground && fileName.equalsIgnoreCase(((CustomBackground) bg).getImage().getName())) {
				return bg;
			}
		}
		return null;
	}

	public Background getCurrentBackground() {
		return currentBackground;
	}

	public void setCurrentBackground(Background currentBackground) {
		this.currentBackground = currentBackground;
	}
}