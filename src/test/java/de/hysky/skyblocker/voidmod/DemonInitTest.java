package de.hysky.skyblocker.voidmod;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class DemonInitTest {
	/** The mod's start calls every @Init method from another package: a class or method that isn't public crashes the game at start. */
	@Test
	void everythingStartedIsPublic() throws IOException {
		Path sources = Path.of("src/main/java/de/hysky/skyblocker/voidmod");
		Assertions.assertTrue(Files.isDirectory(sources), "sources not found");
		Pattern init = Pattern.compile("^\\s*@Init\\b.*\\R\\s*(.*)", Pattern.MULTILINE);
		int found = 0;
		try (Stream<Path> files = Files.walk(sources)) {
			List<Path> all = files.filter(p -> p.toString().endsWith(".java")).toList();
			for (Path p : all) {
				String text = Files.readString(p);
				var m = init.matcher(text);
				while (m.find()) {
					found++;
					Assertions.assertTrue(m.group(1).startsWith("public static void"), p + ": " + m.group(1));
					String name = p.getFileName().toString().replace(".java", "");
					Assertions.assertTrue(Pattern.compile("^public [a-z ]*(class|interface|enum|record) " + name + "\\b", Pattern.MULTILINE).matcher(text).find(), p + " is not public");
				}
			}
		}
		Assertions.assertTrue(found > 10, "only " + found);
	}
}
