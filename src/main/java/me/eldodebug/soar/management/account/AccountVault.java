package me.eldodebug.soar.management.account;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import me.eldodebug.soar.logger.SoarLogger;

/**
 * 账号凭据落盘保护。
 *
 * 首选 Windows DPAPI（Crypt32Util）：密钥由操作系统按「当前用户 + 当前机器」保管，硬盘上不存密钥，
 * 换用户或换机器都解不开。DPAPI 不可用（非 Windows / 缺 jna-platform）时退回 AES-GCM，
 * 密钥单独存 Account.key 并收紧到只有属主可读写。
 *
 * 三条失败路径的保护：
 * 1. 密文解不开但旧明文还在 -> 回退读明文，并立刻重新加密；
 * 2. 密文解不开又要写入   -> 先把旧密文改名成 Account.dat.unreadable-* 留底，再写新的；
 * 3. 写入过程本身出错     -> 先写临时文件、解密校验通过后才原子替换正本，正本不会被写坏。
 */
public final class AccountVault {

	private static final byte[] MAGIC_DPAPI = new byte[] { 'M', 'E', 'W', 'A', 'C', 'C', '0', '2' };
	private static final byte[] MAGIC_AES = new byte[] { 'M', 'E', 'W', 'A', 'C', 'C', '0', '1' };
	private static final int IV_LENGTH = 12;
	private static final int TAG_BITS = 128;
	private static final int KEY_LENGTH = 32;
	private static final SecureRandom RANDOM = new SecureRandom();

	private static Method dpapiProtect;
	private static Method dpapiUnprotect;
	private static boolean dpapiChecked;

	private final File soarDir;
	private final File keyFile;
	private final File secureFile;
	private final File tempFile;
	private final File legacyFile;

	private boolean migratedFromLegacy;

	public AccountVault(File soarDir) {
		this.soarDir = soarDir;
		this.keyFile = new File(soarDir, "Account.key");
		this.secureFile = new File(soarDir, "Account.dat");
		this.tempFile = new File(soarDir, "Account.dat.tmp");
		this.legacyFile = new File(soarDir, "Account.json");
	}

	/** 本次读到的是不是旧版明文存档（调用方据此决定要不要立刻重写一次）。 */
	public boolean isMigratedFromLegacy() {
		return migratedFromLegacy;
	}

	/** 返回明文 JSON；没有任何存档时返回 null。解密失败也返回 null，不抛异常。 */
	public synchronized String read() {

		try {

			if(secureFile.isFile() && secureFile.length() > 0) {

				byte[] raw = Files.readAllBytes(secureFile.toPath());
				String json = decrypt(raw);

				if(json != null) {
					return json;
				}

				SoarLogger.error("Account.dat could not be decrypted. Log in again if accounts are missing.");

				// 密文写坏或迁移中断时明文可能还留着：能读就先读出来，别让账号凭空消失
				if(legacyFile.isFile() && legacyFile.length() > 0) {
					migratedFromLegacy = true;
					return new String(Files.readAllBytes(legacyFile.toPath()), StandardCharsets.UTF_8);
				}

				return null;
			}

			if(legacyFile.isFile() && legacyFile.length() > 0) {
				migratedFromLegacy = true;
				return new String(Files.readAllBytes(legacyFile.toPath()), StandardCharsets.UTF_8);
			}

		} catch (Exception e) {
			SoarLogger.error("Failed to read account vault", e);
		}

		return null;
	}

	/** 加密写入；成功后把旧明文文件删掉，不留明文副本。 */
	public synchronized void write(String json) {

		try {

			// 旧密文当前解不开（换机、换用户、文件损坏）时先留底：
			// 直接覆盖等于把原账号永久抹掉，用户连手工恢复的机会都没有
			if(secureFile.isFile() && secureFile.length() > 0 && decrypt(Files.readAllBytes(secureFile.toPath())) == null) {
				File backup = new File(soarDir, secureFile.getName() + ".unreadable-" + System.currentTimeMillis());
				if(secureFile.renameTo(backup)) {
					SoarLogger.warn("Old account vault was unreadable; kept a copy at " + backup.getName());
				} else {
					SoarLogger.error("Old account vault was unreadable and could not be backed up; aborting write to avoid data loss.");
					return;
				}
			}

			byte[] blob = encrypt(json);

			// 先写临时文件并解密回读，确认密文与密钥配套再替换正本
			Files.write(tempFile.toPath(), blob);

			if(decrypt(Files.readAllBytes(tempFile.toPath())) == null) {
				SoarLogger.error("Account vault round-trip check failed; keeping previous file untouched.");
				tempFile.delete();
				return;
			}

			try {
				Files.move(tempFile.toPath(), secureFile.toPath(),
						StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException notAtomic) {
				Files.move(tempFile.toPath(), secureFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
			}

			harden(secureFile.toPath());
			harden(keyFile.toPath());

			// 明文副本不保留：留一份 .bak 等于什么都没做
			if(legacyFile.isFile()) {
				if(!legacyFile.delete()) {
					SoarLogger.error("Failed to remove plaintext Account.json after encryption");
				}
			}

			migratedFromLegacy = false;

		} catch (Exception e) {
			SoarLogger.error("Failed to write account vault", e);
		}
	}

	private static synchronized boolean dpapi() {

		if(!dpapiChecked) {

			dpapiChecked = true;

			try {
				Class<?> crypt32 = Class.forName("com.sun.jna.platform.win32.Crypt32Util");
				// jna-platform 的静态方法名带 crypt 前缀：cryptProtectData / cryptUnprotectData
				dpapiProtect = crypt32.getMethod("cryptProtectData", byte[].class);
				dpapiUnprotect = crypt32.getMethod("cryptUnprotectData", byte[].class);
			} catch (Throwable t) {
				dpapiProtect = null;
				dpapiUnprotect = null;
			}
		}

		return dpapiProtect != null && dpapiUnprotect != null;
	}

	/** 只读取现有密钥；不存在或长度不对返回 null，绝不新建（解密路径不能产生副作用）。 */
	private SecretKeySpec readKey() {

		try {
			if(keyFile.isFile() && keyFile.length() == KEY_LENGTH) {
				return new SecretKeySpec(Files.readAllBytes(keyFile.toPath()), "AES");
			}
		} catch (Exception ignored) {
		}

		return null;
	}

	private SecretKeySpec loadKey() throws Exception {

		SecretKeySpec existing = readKey();

		if(existing != null) {
			return existing;
		}

		byte[] key = new byte[KEY_LENGTH];
		RANDOM.nextBytes(key);

		Files.write(keyFile.toPath(), key);
		harden(keyFile.toPath());

		return new SecretKeySpec(key, "AES");
	}

	private byte[] encrypt(String json) throws Exception {

		byte[] plain = json.getBytes(StandardCharsets.UTF_8);

		if(dpapi()) {
			try {
				byte[] sealed = (byte[]) dpapiProtect.invoke(null, plain);
				if(sealed != null && sealed.length > 0) {
					return concat(MAGIC_DPAPI, sealed);
				}
			} catch (Throwable t) {
				SoarLogger.warn("DPAPI protect failed, falling back to AES: " + t.getMessage());
			}
		}

		byte[] iv = new byte[IV_LENGTH];
		RANDOM.nextBytes(iv);

		Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(Cipher.ENCRYPT_MODE, loadKey(), new GCMParameterSpec(TAG_BITS, iv));
		cipher.updateAAD(MAGIC_AES);

		byte[] payload = cipher.doFinal(plain);
		byte[] out = new byte[MAGIC_AES.length + IV_LENGTH + payload.length];

		System.arraycopy(MAGIC_AES, 0, out, 0, MAGIC_AES.length);
		System.arraycopy(iv, 0, out, MAGIC_AES.length, IV_LENGTH);
		System.arraycopy(payload, 0, out, MAGIC_AES.length + IV_LENGTH, payload.length);

		return out;
	}

	private String decrypt(byte[] raw) {

		if(startsWith(raw, MAGIC_DPAPI)) {

			if(!dpapi()) {
				return null;
			}

			try {
				byte[] plain = (byte[]) dpapiUnprotect.invoke(null, Arrays.copyOfRange(raw, MAGIC_DPAPI.length, raw.length));
				return plain == null ? null : new String(plain, StandardCharsets.UTF_8);
			} catch (Throwable t) {
				SoarLogger.error("DPAPI unprotect failed (different user or machine?): " + t.getMessage());
				return null;
			}
		}

		if(startsWith(raw, MAGIC_AES)) {

			if(raw.length <= MAGIC_AES.length + IV_LENGTH) {
				return null;
			}

			SecretKeySpec key = readKey();

			if(key == null) {
				SoarLogger.error("Account.key is missing; AES vault cannot be decrypted.");
				return null;
			}

			try {
				byte[] iv = Arrays.copyOfRange(raw, MAGIC_AES.length, MAGIC_AES.length + IV_LENGTH);
				byte[] payload = Arrays.copyOfRange(raw, MAGIC_AES.length + IV_LENGTH, raw.length);

				Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
				cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
				cipher.updateAAD(MAGIC_AES);

				return new String(cipher.doFinal(payload), StandardCharsets.UTF_8);

			} catch (Exception e) {
				return null;
			}
		}

		// 不是已知容器格式就按明文处理：给手工放进去或写坏的文件留条活路
		return new String(raw, StandardCharsets.UTF_8);
	}

	private static boolean startsWith(byte[] data, byte[] prefix) {

		if(data.length < prefix.length) {
			return false;
		}

		for(int i = 0; i < prefix.length; i++) {
			if(data[i] != prefix[i]) {
				return false;
			}
		}

		return true;
	}

	private static byte[] concat(byte[] head, byte[] tail) {

		byte[] out = new byte[head.length + tail.length];

		System.arraycopy(head, 0, out, 0, head.length);
		System.arraycopy(tail, 0, out, head.length, tail.length);

		return out;
	}

	/** 收紧到只有属主可读写。平台不支持或权限不足时静默跳过，不影响主流程。 */
	private void harden(Path path) {

		if(!Files.exists(path)) {
			return;
		}

		try {
			AclFileAttributeView acl = Files.getFileAttributeView(path, AclFileAttributeView.class);
			if(acl != null) {
				UserPrincipal owner = acl.getOwner();
				AclEntry entry = AclEntry.newBuilder()
						.setType(AclEntryType.ALLOW)
						.setPrincipal(owner)
						.setPermissions(EnumSet.allOf(AclEntryPermission.class))
						.build();
				acl.setAcl(Collections.singletonList(entry));
				return;
			}
		} catch (Exception ignored) {
		}

		try {
			Set<PosixFilePermission> perms = PosixFilePermissions.fromString("rw-------");
			Files.setPosixFilePermissions(path, perms);
		} catch (Exception ignored) {
		}
	}
}
