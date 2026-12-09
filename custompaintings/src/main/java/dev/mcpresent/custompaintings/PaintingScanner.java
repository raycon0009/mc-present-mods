package dev.mcpresent.custompaintings;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;

import dev.mcpresent.custompaintings.sync.FileNames;
import dev.mcpresent.custompaintings.sync.Hashing;
import dev.mcpresent.custompaintings.sync.SyncedContent;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Scans {@code <game dir>/custom_paintings} and turns every image into a
 * painting variant (data pack) plus a texture (resource pack for clients).
 *
 * <p>Size in blocks comes from the image's aspect ratio (1x1 up to 4x4), or
 * from a suffix in the file name such as {@code beach_4x3.png} (up to 16x16).
 * Images are centre-cropped to that shape and scaled down so the painting
 * atlas stays a sensible size.
 */
public final class PaintingScanner {
	private static final Logger LOGGER = LoggerFactory.getLogger(CustomPaintings.MOD_ID);
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
	private static final Set<String> EXTENSIONS = Set.of("png", "jpg", "jpeg", "bmp", "gif");
	private static final Pattern SIZE_SUFFIX = Pattern.compile("^(.*?)[ _-]*(\\d{1,2})x(\\d{1,2})$", Pattern.CASE_INSENSITIVE);
	private static final int MAX_AUTO_BLOCKS = 4;
	private static final int MAX_PIXELS_PER_BLOCK = 128;
	private static final int MAX_TEXTURE_SIZE = 1024;

	private record Processed(long size, long modified, int width, int height, byte[] png, String hash) {
	}

	/** Decoding and scaling images is slow; reuse results for unchanged files. */
	private static final Map<Path, Processed> CACHE = new HashMap<>();

	private PaintingScanner() {
	}

	public static Path folder() {
		return FabricLoader.getInstance().getGameDir().resolve("custom_paintings");
	}

	public static synchronized SyncedContent scan() {
		SyncedContent.Builder content = new SyncedContent.Builder();
		Set<String> usedIds = new HashSet<>();
		List<Path> files;
		try {
			files = FileNames.list(folder(), EXTENSIONS);
		} catch (IOException e) {
			LOGGER.error("Could not read {}", folder(), e);
			return SyncedContent.EMPTY;
		}

		int count = 0;
		for (Path file : files) {
			String base = FileNames.baseName(file);
			int[] forced = null;
			Matcher m = SIZE_SUFFIX.matcher(base);
			if (m.matches()) {
				int w = Integer.parseInt(m.group(2));
				int h = Integer.parseInt(m.group(3));
				if (w >= 1 && w <= 16 && h >= 1 && h <= 16) {
					forced = new int[] {w, h};
					if (!m.group(1).isEmpty()) {
						base = m.group(1);
					}
				}
			}

			Processed painting;
			try {
				painting = process(file, forced);
			} catch (IOException e) {
				LOGGER.warn("Skipping {}: {}", file.getFileName(), e.getMessage());
				continue;
			}
			String id = FileNames.uniqueId(base, usedIds);

			JsonObject variant = new JsonObject();
			variant.addProperty("asset_id", CustomPaintings.MOD_ID + ":" + id);
			variant.addProperty("width", painting.width());
			variant.addProperty("height", painting.height());
			JsonObject title = new JsonObject();
			title.addProperty("text", FileNames.title(base));
			title.addProperty("color", "yellow");
			variant.add("title", title);
			content.data("data/" + CustomPaintings.MOD_ID + "/painting_variant/" + id + ".json", GSON.toJson(variant));

			byte[] png = painting.png();
			content.clientFile("assets/" + CustomPaintings.MOD_ID + "/textures/painting/" + id + ".png",
					painting.hash(), png.length, () -> new java.io.ByteArrayInputStream(png));
			count++;
		}
		LOGGER.info("Loaded {} painting(s) from {}", count, folder());
		return content.build();
	}

	private static Processed process(Path file, int[] forced) throws IOException {
		long size = Files.size(file);
		long modified = Files.getLastModifiedTime(file).toMillis();
		Processed cached = CACHE.get(file);
		if (cached != null && cached.size() == size && cached.modified() == modified
				&& (forced == null || (cached.width() == forced[0] && cached.height() == forced[1]))) {
			return cached;
		}

		BufferedImage source = ImageIO.read(file.toFile());
		if (source == null) {
			throw new IOException("not a readable image");
		}
		int[] blocks = forced != null ? forced : bestSize(source.getWidth(), source.getHeight());
		int w = blocks[0];
		int h = blocks[1];

		// Centre-crop to exactly w:h.
		int srcW = source.getWidth();
		int srcH = source.getHeight();
		int cropW = srcW;
		int cropH = (int) Math.round((double) srcW * h / w);
		if (cropH > srcH) {
			cropH = srcH;
			cropW = (int) Math.round((double) srcH * w / h);
		}
		BufferedImage cropped = source.getSubimage((srcW - cropW) / 2, (srcH - cropH) / 2, cropW, cropH);

		// Pixels per block: a power of two (keeps mipmaps working), not more than
		// the source has, between 16 and 128, and the texture at most 1024 px.
		int ppb = 16;
		while (ppb * 2 <= MAX_PIXELS_PER_BLOCK
				&& ppb * 2 * Math.max(w, h) <= MAX_TEXTURE_SIZE
				&& ppb * 2 <= Math.min(cropW / w, cropH / h)) {
			ppb *= 2;
		}
		BufferedImage scaled = resize(cropped, w * ppb, h * ppb);

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(scaled, "png", out);
		byte[] png = out.toByteArray();
		Processed result = new Processed(size, modified, w, h, png, Hashing.sha1(png));
		CACHE.put(file, result);
		return result;
	}

	/**
	 * The block size (1..4 each way) whose shape is closest to the image. Among
	 * equally good shapes (2x1 vs 4x2, 2x2 vs 3x3) the one nearest 6 blocks in
	 * area wins: a square photo is 2x2, 16:9 is 4x2, a 1:2 portrait is 2x4.
	 */
	static int[] bestSize(int imageW, int imageH) {
		double target = Math.log((double) imageW / imageH);
		int[] best = {1, 1};
		double bestError = Double.MAX_VALUE;
		for (int w = 1; w <= MAX_AUTO_BLOCKS; w++) {
			for (int h = 1; h <= MAX_AUTO_BLOCKS; h++) {
				double error = Math.abs(Math.log((double) w / h) - target);
				int areaScore = Math.abs(w * h - 6);
				int bestAreaScore = Math.abs(best[0] * best[1] - 6);
				boolean better = error < bestError - 1e-9
						|| (Math.abs(error - bestError) <= 1e-9
								&& (areaScore < bestAreaScore || (areaScore == bestAreaScore && w * h > best[0] * best[1])));
				if (better) {
					best = new int[] {w, h};
					bestError = error;
				}
			}
		}
		return best;
	}

	/** Good-quality resize: halve step by step, then a final bicubic pass. */
	private static BufferedImage resize(BufferedImage image, int targetW, int targetH) {
		BufferedImage current = toArgb(image);
		while (current.getWidth() / 2 >= targetW && current.getHeight() / 2 >= targetH) {
			current = draw(current, current.getWidth() / 2, current.getHeight() / 2);
		}
		if (current.getWidth() != targetW || current.getHeight() != targetH) {
			current = draw(current, targetW, targetH);
		}
		return current;
	}

	private static BufferedImage toArgb(BufferedImage image) {
		BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = copy.createGraphics();
		g.drawImage(image, 0, 0, null);
		g.dispose();
		return copy;
	}

	private static BufferedImage draw(BufferedImage image, int w, int h) {
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.drawImage(image, 0, 0, w, h, null);
		g.dispose();
		return out;
	}
}
