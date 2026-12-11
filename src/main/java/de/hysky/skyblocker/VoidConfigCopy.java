package de.hysky.skyblocker;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Void keeps its own config: {@code config/void.json} and {@code config/void/}.
 * On the very first start both are COPIED from Skyblocker's {@code config/skyblocker.json} and
 * {@code config/skyblocker/} (settings, protected items, waypoints, HUD layout ...).
 * Skyblocker's own files are only read, never changed, moved or deleted - so Skyblocker still works
 * exactly as before if it is put back into the mods folder.
 */
public final class VoidConfigCopy {
	private static final Logger LOGGER = LogUtils.getLogger();
	public static final Path CONFIG_FILE;
	public static final Path CONFIG_DIR;

	static {
		Path config = FabricLoader.getInstance().getConfigDir();
		CONFIG_FILE = config.resolve("void.json");
		CONFIG_DIR = config.resolve("void");
		copyOnce(config.resolve("skyblocker.json"), CONFIG_FILE, config.resolve("skyblocker"), CONFIG_DIR);
	}

	private VoidConfigCopy() {}

	private static void copyOnce(Path fromFile, Path toFile, Path fromDir, Path toDir) {
		try {
			if (!Files.exists(toFile) && Files.isRegularFile(fromFile)) {
				Files.copy(fromFile, toFile, StandardCopyOption.COPY_ATTRIBUTES);
				LOGGER.info("[Demon] Copied your Skyblocker settings to {}", toFile.getFileName());
			}
			if (!Files.exists(toDir) && Files.isDirectory(fromDir)) {
				Files.walkFileTree(fromDir, new SimpleFileVisitor<>() {
					@Override
					public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
						Files.createDirectories(toDir.resolve(fromDir.relativize(dir).toString()));
						return FileVisitResult.CONTINUE;
					}

					@Override
					public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
						Files.copy(file, toDir.resolve(fromDir.relativize(file).toString()), StandardCopyOption.COPY_ATTRIBUTES);
						return FileVisitResult.CONTINUE;
					}
				});
				LOGGER.info("[Demon] Copied your Skyblocker data folder to {}", toDir.getFileName());
			}
		} catch (IOException e) {
			LOGGER.error("[Demon] Could not copy the Skyblocker config - starting with defaults", e);
		}
	}
}
