package me.eldodebug.soar.management.account;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.injection.interfaces.IMixinMinecraft;
import me.eldodebug.soar.logger.SoarLogger;
import me.eldodebug.soar.management.account.cookie.CookieAuth;
import me.eldodebug.soar.management.account.microsoft.MicrosoftAuthentication;
import me.eldodebug.soar.management.file.FileManager;
import me.eldodebug.soar.utils.JsonUtils;
import me.eldodebug.soar.utils.Multithreading;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Session;

public class AccountManager {

	private Minecraft mc = Minecraft.getMinecraft();
	
	private ArrayList<Account> accounts = new ArrayList<Account>();
	private MicrosoftAuthentication authenticator = new MicrosoftAuthentication();
	private AccountVault vault;
	private String currentAccount;
	
	public AccountManager() {
		
		FileManager fileManager = Soar.getInstance().getFileManager();
		File microsoftDir = new File(fileManager.getExternalDir(), "microsoft");
		File skinDir = new File(fileManager.getCacheDir(), "skin");
		
		if(!microsoftDir.exists()) {
			fileManager.createDir(microsoftDir);
		}
		
		if(!skinDir.exists()) {
			fileManager.createDir(skinDir);
		}
		
		vault = new AccountVault(fileManager.getSoarDir());
		load();
		
		// 启动器传来的正版 session 优先，先登记成 LAUNCHER 账号再决定用哪个
		adoptLauncherSession();
		
		Account current = getAccountByName(currentAccount);
		
		if(current != null) {
			
			AccountType type = current.getType();
			
			if(type == null) {
				type = AccountType.OFFLINE;
			}
			
			if(type.equals(AccountType.MICROSOFT)) {
				Multithreading.runAsync(()-> {
					authenticator.loginWithRefreshToken(current.getRefreshToken());
				});
			}else if(type.equals(AccountType.TOKEN) || type.equals(AccountType.LAUNCHER)) {
				
				// TOKEN / LAUNCHER 账号：存档里的 token 本身就是可用的 session
				applyStoredSession(current);
			}else if(type.equals(AccountType.COOKIE)) {
				
				// Cookie 账号：先用存档里的 Minecraft token，再用微软刷新令牌后台续期
				applyStoredSession(current);
				if(current.getMsRefreshToken() != null && !current.getMsRefreshToken().isEmpty()) {
					Multithreading.runAsync(() -> refreshCookieSession(current));
				}
			}else {
				
				// 启动器没有传入正版 session：使用上次选择的离线账号
				applyOfflineSession(current);
			}
		}
	}
	
	// 切换账号：微软账号用 refresh token 异步登录，离线账号直接应用离线 session
	public void switchAccount(Account account) {
		
		if(account == null) {
			return;
		}
		
		if(account.getType().equals(AccountType.MICROSOFT)) {
			
			String refreshToken = account.getRefreshToken();
			
			if(refreshToken == null || refreshToken.isEmpty() || refreshToken.equals("0")) {
				SoarLogger.error("This account has no valid refresh token, please login with Microsoft again.");
				return;
			}
			
			Multithreading.runAsync(()-> {
				authenticator.loginWithRefreshToken(refreshToken);
			});
		}else if(account.getType().equals(AccountType.TOKEN) || account.getType().equals(AccountType.LAUNCHER)) {
			// 启动器/TOKEN 账号保存了可用的正版 token，切回来必须恢复真实会话，不能当离线处理
			setCurrentAccount(account);
			applyStoredSession(account);
			save();
		}else if(account.getType().equals(AccountType.COOKIE)) {
			setCurrentAccount(account);
			applyStoredSession(account);
			if(account.getMsRefreshToken() != null && !account.getMsRefreshToken().isEmpty()) {
				Multithreading.runAsync(() -> refreshCookieSession(account));
			}
			save();
		}else {
			applyOfflineSession(account);
			setCurrentAccount(account);
			save();
		}
	}
	
	// Cookie 账号：用保存的微软刷新令牌续期；失败时保留旧会话
	public void refreshCookieSession(Account acc) {
		
		if(acc == null || acc.getMsRefreshToken() == null || acc.getMsRefreshToken().isEmpty()) {
			return;
		}
		
		try {
			CookieAuth.MinecraftProfile profile = CookieAuth.profileFromRefreshToken(acc.getMsRefreshToken());
			acc.setRefreshToken(profile.token);
			if(profile.refreshToken != null && !profile.refreshToken.isEmpty()) {
				acc.setMsRefreshToken(profile.refreshToken);
			}
			if(acc == getCurrentAccount()) {
				applyStoredSession(acc);
			}
			save();
		}catch(Throwable t) {
			SoarLogger.error("Cookie session refresh failed: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
		}
	}
	
	// 应用离线账号：UUID/Token 使用占位值，皮肤使用本地缓存
	public void applyOfflineSession(Account acc) {
		
		if(acc == null) {
			return;
		}
		
		((IMixinMinecraft) mc).setSession(new Session(acc.getName(), "0", "0", "mojang"));
		
		File skinFile = new File(new File(Soar.getInstance().getFileManager().getCacheDir(), "skin"), acc.getName() + ".png");
		
		if(skinFile.exists()) {
			acc.setSkinFile(skinFile);
		}else {
			mc.getTextureManager().bindTexture(new ResourceLocation("textures/entity/steve.png"));
		}
	}
	
	// 把存档里的账号原样当 session 用（TOKEN / LAUNCHER 账号）
	public void applyStoredSession(Account acc) {
		
		if(acc == null) {
			return;
		}
		
		String token = acc.getRefreshToken();
		
		if(token == null || token.isEmpty() || token.equals("0")) {
			applyOfflineSession(acc);
			return;
		}
		
		((IMixinMinecraft) mc).setSession(new Session(acc.getName(), acc.getUuid(), token, "mojang"));
		
		File skinFile = new File(new File(Soar.getInstance().getFileManager().getCacheDir(), "skin"), acc.getName() + ".png");
		
		if(skinFile.exists()) {
			acc.setSkinFile(skinFile);
		}
	}
	
	// 启动器是否传入了正版 session（离线 session 的 token 是 "0"）
	public boolean hasPremiumLauncherSession() {
		
		Session session = mc.getSession();
		
		if(session == null || session.getToken() == null) {
			return false;
		}
		
		return session.getToken().length() > 32;
	}
	
	// 正版启动时，把启动器传入的 session 登记成 LAUNCHER 账号并设为当前
	public void adoptLauncherSession() {
		
		Session session = mc.getSession();
		
		if(session == null) {
			return;
		}
		
		String token = session.getToken();
		String name = session.getUsername();
		
		// 离线 session 的 token 很短（"0" 之类的占位），只有正版 token 才够长
		if(token == null || token.length() < 100) {
			return;
		}
		
		if(name == null || name.trim().isEmpty()) {
			return;
		}
		
		Account old = getAccountByName(name);
		
		// 已有微软 / Cookie 账号时不要替换成 LAUNCHER：启动器只给一个会话令牌，
		// 拿它覆盖会把这个账号的微软刷新令牌永久丢掉，之后再也无法自动续期。
		// 这两种账号自身有续期路径（微软走 refresh token，Cookie 走 ms 刷新令牌），
		// 保留原对象、只把当前账号指过去即可。
		if(old != null && (old.getType() == AccountType.MICROSOFT || old.getType() == AccountType.COOKIE)) {
			currentAccount = name;
			save();
			return;
		}
		
		if(old != null) {
			accounts.remove(old);
		}
		
		accounts.add(new Account(name, session.getPlayerID(), token, AccountType.LAUNCHER));
		
		currentAccount = name;
		
		save();
	}
	
	public synchronized void save() {
		
		try {
			 
			Gson gson = new Gson();
			JsonObject jsonObject = new JsonObject();
			JsonArray jsonArray = new JsonArray();
			
			jsonObject.addProperty("Current Account", currentAccount);
			
			for(Account acc : accounts) {
				
				JsonObject accJsonObject = new JsonObject();
				
				accJsonObject.addProperty("Name", acc.getName());
				accJsonObject.addProperty("UUID", acc.getUuid());
				accJsonObject.addProperty("Refresh Token", acc.getRefreshToken());
				accJsonObject.addProperty("Account Type", acc.getType().getId());
				if(acc.getMsRefreshToken() != null && !acc.getMsRefreshToken().isEmpty()) {
					accJsonObject.addProperty("Microsoft Refresh Token", acc.getMsRefreshToken());
				}
				
				jsonArray.add(accJsonObject);
			}
			
			jsonObject.add("Accounts", jsonArray);
			
			// 凭据不落明文：交给 vault 加密，密钥与密文分文件保存
			vault.write(gson.toJson(jsonObject));
		} catch (Exception e) {
			SoarLogger.error("Failed to save account", e);
		}
	}
	
	public void load() {
		
		// 先解析到局部列表，全部成功后才替换内存里的账号：
		// 读失败或解析失败时不能把已经载入的账号清空
		ArrayList<Account> loadedAccounts = new ArrayList<Account>();
		String loadedCurrent = "null";
		
		try {
			
			String json = vault.read();
			
			if(json == null || json.trim().isEmpty()) {
				return;
			}
			
			Gson gson = new Gson();
			JsonObject jsonObject = gson.fromJson(json, JsonObject.class);
			
			if(jsonObject != null && jsonObject.isJsonObject()) {
				
				JsonArray jsonArray = JsonUtils.getArrayProperty(jsonObject, "Accounts");
				
				loadedCurrent = JsonUtils.getStringProperty(jsonObject, "Current Account", "null");
				
				if(jsonArray != null) {
					
					Iterator<JsonElement> iterator = jsonArray.iterator();
					
					while(iterator.hasNext()) {
						
						JsonElement jsonElement = (JsonElement) iterator.next();
						JsonObject accJsonObject = gson.fromJson(jsonElement, JsonObject.class);
						
						Account loaded = new Account(JsonUtils.getStringProperty(accJsonObject, "Name", "null"), JsonUtils.getStringProperty(accJsonObject, "UUID", "null"),
								JsonUtils.getStringProperty(accJsonObject, "Refresh Token", "0"), loadType(JsonUtils.getIntProperty(accJsonObject, "Account Type", 0)));
						loaded.setMsRefreshToken(JsonUtils.getStringProperty(accJsonObject, "Microsoft Refresh Token", ""));
						loadedAccounts.add(loaded);
					}
				}
			}
			
			// 走到这里说明存档完整解析过：安全替换内存里的账号
			accounts.clear();
			accounts.addAll(loadedAccounts);
			currentAccount = loadedCurrent;
			
			// 读到的是旧版明文存档：马上重写成密文，并删掉明文
			if(vault.isMigratedFromLegacy()) {
				save();
			}
		} catch (Exception e) {
			SoarLogger.error("Failed to load account", e);
		}
	}
	
	// 存档里的账号类型 id 认不出来时退回离线，避免拿到 null 直接崩
	private AccountType loadType(int id) {
		
		AccountType type = AccountType.getAccountTypeById(id);
		
		return type == null ? AccountType.OFFLINE : type;
	}
	
	public Account getCurrentAccount() {
		return getAccountByName(currentAccount);
	}
	
	public void setCurrentAccount(Account account) {
		
		// 传 null 时写回与存档默认值一致的占位，避免空指针
		this.currentAccount = account == null ? "null" : account.getName();
	}

	/**
	 * 删除账号并存档。删掉的正好是当前账号时，自动切到列表里第一个可用账号；
	 * 列表空了就把当前指针清成占位值，不留一个指向已删除名字的悬空指针。
	 */
	public synchronized void removeAccount(Account account) {
		
		if(account == null) {
			return;
		}
		
		accounts.remove(account);
		
		if(account.getName() != null && account.getName().equals(currentAccount)) {
			
			Account next = accounts.isEmpty() ? null : accounts.get(0);
			
			if(next == null) {
				currentAccount = "null";
			}else {
				currentAccount = next.getName();
				applyStoredSession(next);
			}
		}
		
		save();
	}
	
	public Account getAccountByName(String name) {
		
		for(Account acc : accounts) {
			if(acc.getName().equals(name)) {
				return acc;
			}
		}
		
		return null;
	}
	
	public ArrayList<Account> getAccounts() {
		return accounts;
	}

	public MicrosoftAuthentication getAuthenticator() {
		return authenticator;
	}
}