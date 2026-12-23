package de.hysky.skyblocker.voidmod;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything about your buddy, saved inside Demon's settings. */
public final class DemonBuddySettings {
	/** Off until you switch it on in /demon buddy. */
	public boolean on = false;
	public boolean mini = false;
	public String color = "#74A12E";
	public String skin = "";
	/** Wear the colour of the dye you are hunting (the first one pinned to the HUD). */
	public boolean followDye = false;
	public String hat = "";
	public String face = "";
	public String neck = "";
	/** No hat picked: a Santa hat in December, a pumpkin before Halloween, bunny ears around Easter. */
	public boolean season = true;
	public List<Button> buttons = examples();
	public List<Line> lines = new ArrayList<>(List.of(new Line("{coins_per_hour} / h", "RAINBOW", "DARK", "#FFD15C", "#FF7AB8"),
			new Line("{dye}: {dye_progress}", "GRADIENT", "PILL", "#A6D65C", "#E6F59A")));
	/** What it does when: trigger -> animation, "random", "playful" or "none". */
	public Map<String, String> when = new LinkedHashMap<>();
	public List<String> idle = new ArrayList<>(IDLE);
	public boolean showInventory = true;
	public boolean showWorld = true;
	public boolean ring = true;
	/** A small one on your screen in first person: on, its middle (part of the screen), size in percent, with your text. */
	public boolean showHud = true;
	public float hudX = 0.72f;
	public float hudY = 0.42f;
	public int hudSize = 100;
	public boolean hudText = false;
	/** It flies to what you hit, and around a little while nothing happens. */
	public boolean hudFly = true;
	public boolean hideDungeons = false;
	/** Other Demon players see it / you see theirs. */
	public boolean share = true;
	public boolean others = true;
	public int size = 100;
	public boolean left = false;
	/** Animation in the inventory: pictures per second (0 = still). */
	public int fps = 30;
	/** Dragged somewhere else in the inventory (GUI pixels). */
	public int moveX = 0;
	public int moveY = 0;
	/** The look last sent to the Demon server. */
	public String sent = "";

	public static final List<String> IDLE = List.of("breathe", "look", "sit", "nap", "juggle", "twirl", "paint", "bubble");
	/** Triggers with their name in the menu and what happens until you change it. */
	public static final Map<String, String[]> WHEN = when();

	private static Map<String, String[]> when() {
		Map<String, String[]> m = new LinkedHashMap<>();
		m.put("still", new String[]{"Standing still", "random"});
		m.put("walk", new String[]{"Walking", "walk"});
		m.put("sprint", new String[]{"Sprinting", "run"});
		m.put("sneak", new String[]{"Sneaking", "sneak"});
		m.put("fall", new String[]{"Falling or flying", "float"});
		m.put("mining", new String[]{"Mining", "mine"});
		m.put("combat", new String[]{"Fighting", "sword"});
		m.put("digging", new String[]{"Digging burrows", "dig"});
		m.put("farming", new String[]{"Farming", "farm"});
		m.put("fishing", new String[]{"Fishing", "fish"});
		m.put("foraging", new String[]{"Chopping wood", "chop"});
		m.put("join", new String[]{"Joining SkyBlock", "wave"});
		m.put("dyedrop", new String[]{"A dye drops", "dye"});
		m.put("bossdown", new String[]{"Slayer boss killed", "boss"});
		m.put("levelup", new String[]{"Level up", "level"});
		m.put("click", new String[]{"You click your buddy", "playful"});
		m.put("lowhp", new String[]{"Low health", "low"});
		m.put("death", new String[]{"You die", "faint"});
		return m;
	}

	/** One button of the ring. {@code type}: COMMAND, PANEL (numbers, {n} in the command) or PAGE (a Demon menu). */
	public static final class Button {
		public String icon = "minecraft:chest";
		public String name = "New button";
		public String type = "COMMAND";
		public String command = "/warp hub";
		public int from = 1;
		public int to = 9;
		public String color = "#B78CFF";

		public Button() {}

		Button(String icon, String name, String type, String command, int from, int to, String color) {
			this.icon = icon;
			this.name = name;
			this.type = type;
			this.command = command;
			this.from = from;
			this.to = to;
			this.color = color;
		}
	}

	/** One line of text. {@code style}: PLAIN, GRADIENT or RAINBOW; {@code box}: NONE, DARK or a box of the custom names; {@code where}: ALWAYS, INV or F5. */
	public static final class Line {
		public String text = "{time}";
		public String style = "PLAIN";
		public String box = "DARK";
		public String c1 = "#FFFFFF";
		public String c2 = "#B78CFF";
		public String where = "ALWAYS";

		public Line() {}

		Line(String text, String style, String box, String c1, String c2) {
			this.text = text;
			this.style = style;
			this.box = box;
			this.c1 = c1;
			this.c2 = c2;
		}
	}

	static List<Button> examples() {
		return new ArrayList<>(List.of(new Button("minecraft:bundle", "Backpacks", "PANEL", "/backpack {n}", 1, 18, "#E8A34D"),
				new Button("minecraft:ender_chest", "Ender Chest", "PANEL", "/enderchest {n}", 1, 9, "#58C9A0"),
				new Button("minecraft:diamond_sword", "Skills", "COMMAND", "/skills", 1, 9, "#FFD95E"),
				new Button("minecraft:experience_bottle", "RNG Meter", "COMMAND", "/rngmeter", 1, 9, "#FF6B7A"),
				new Button("minecraft:leather_chestplate", "Wardrobe", "PANEL", "/wardrobe {n}", 1, 3, "#6FA4FF"),
				new Button("minecraft:bone", "Pets", "COMMAND", "/pets", 1, 9, "#E6E0CF"),
				new Button("minecraft:purple_dye", "Dyes", "PAGE", "Dyes", 1, 9, "#C77DFF"),
				new Button("minecraft:gold_ingot", "Sacks", "COMMAND", "/sacks", 1, 9, "#C79A5C")));
	}

	/** Files written by hand or by an older version: nothing may be missing. */
	DemonBuddySettings clean() {
		if (buttons == null) buttons = new ArrayList<>();
		if (lines == null) lines = new ArrayList<>();
		if (when == null) when = new LinkedHashMap<>();
		if (idle == null) idle = new ArrayList<>(IDLE);
		buttons.removeIf(b -> b == null || b.command == null || b.name == null || b.icon == null || b.type == null || b.color == null);
		lines.removeIf(l -> l == null || l.text == null || l.style == null || l.box == null || l.where == null || l.c1 == null || l.c2 == null);
		while (buttons.size() > 12) buttons.removeLast();
		while (lines.size() > 4) lines.removeLast();
		hudSize = Math.max(50, Math.min(250, hudSize));
		if (!(hudX >= 0 && hudX <= 1)) hudX = 0.72f;
		if (!(hudY >= 0 && hudY <= 1)) hudY = 0.42f;
		return this;
	}

	String animation(String trigger) {
		String v = when.get(trigger);
		return v == null ? WHEN.get(trigger)[1] : v;
	}

	DemonBuddyLook look() {
		int c = rgb(color, 0x74A12E);
		if (followDye) {
			DemonDyes.Dye d = DemonBuddyText.hunted();
			if (d != null) c = d.color();
		}
		String h = hat == null ? "" : hat;
		if (h.isEmpty() && season) h = seasonHat(LocalDate.now());
		String name = skin == null || skin.isEmpty() ? net.minecraft.client.Minecraft.getInstance().getUser().getName() : skin;
		return new DemonBuddyLook(mini, c, name, h, face, neck, size, left);
	}

	static String seasonHat(LocalDate day) {
		int md = day.getMonthValue() * 100 + day.getDayOfMonth();
		if (md >= 1201) return "santa";
		if (md >= 1017 && md <= 1101) return "pumpkin";
		// Easter Sunday (the usual formula), a week before until the day after
		int y = day.getYear();
		int a = y % 19;
		int b = y / 100;
		int c = y % 100;
		int h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30;
		int l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7;
		int m = (a + 11 * h + 22 * l) / 451;
		LocalDate easter = LocalDate.of(y, (h + l - 7 * m + 114) / 31, (h + l - 7 * m + 114) % 31 + 1);
		return !day.isBefore(easter.minusDays(7)) && !day.isAfter(easter.plusDays(1)) ? "bunny" : "";
	}

	static int rgb(String hex, int otherwise) {
		Integer c = hex == null ? null : VoidNameStyle.color(hex);
		return c == null ? otherwise : c;
	}
}
