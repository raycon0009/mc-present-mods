package dev.mcpresent.sharedtemplate.sync;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

public final class Hashing {
	private static final Pattern SHA1 = Pattern.compile("[0-9a-f]{40}");

	private Hashing() {
	}

	public static MessageDigest newDigest() {
		try {
			return MessageDigest.getInstance("SHA-1");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	public static String sha1(byte[] bytes) {
		return HexFormat.of().formatHex(newDigest().digest(bytes));
	}

	public static String sha1(Path file) throws IOException {
		MessageDigest digest = newDigest();
		try (InputStream in = Files.newInputStream(file)) {
			byte[] buf = new byte[1 << 16];
			int n;
			while ((n = in.read(buf)) > 0) {
				digest.update(buf, 0, n);
			}
		}
		return HexFormat.of().formatHex(digest.digest());
	}

	/** True for a lowercase hex SHA-1; used before turning a hash from the network into a file name. */
	public static boolean isValid(String hash) {
		return hash != null && SHA1.matcher(hash).matches();
	}
}
