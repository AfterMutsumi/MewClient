package me.eldodebug.soar.management.account;

import java.io.File;

public class Account {

	private String name, uuid, refreshToken;
	// Cookie 账号的微软刷新令牌；refreshToken 字段仍保存 Minecraft 访问令牌（会话 token）
	private String msRefreshToken = "";
	private File skinFile;
	private AccountType type;
	
	public Account(String name, String uuid, String refreshToken, AccountType type) {
		this.name = name;
		this.uuid = uuid;
		this.refreshToken = refreshToken;
		this.type = type;
	}

	public String getName() {
		return name;
	}

	public String getUuid() {
		return uuid;
	}

	public String getRefreshToken() {
		return refreshToken;
	}

	public AccountType getType() {
		return type;
	}

	public File getSkinFile() {
		return skinFile;
	}

	public String getMsRefreshToken() {
		return msRefreshToken;
	}

	public void setMsRefreshToken(String msRefreshToken) {
		this.msRefreshToken = msRefreshToken == null ? "" : msRefreshToken;
	}

	public void setRefreshToken(String refreshToken) {
		this.refreshToken = refreshToken;
	}

	public void setUuid(String uuid) {
		this.uuid = uuid;
	}

	public void setSkinFile(File skinFile) {
		this.skinFile = skinFile;
	}
}
