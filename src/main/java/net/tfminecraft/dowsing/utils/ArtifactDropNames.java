package net.tfminecraft.dowsing.utils;

import org.apache.commons.lang.WordUtils;
import org.bukkit.Bukkit;

import net.tfminecraft.dowsing.Texts;
import net.tfminecraft.tlibs.feedback.Arg;

public final class ArtifactDropNames {

	private ArtifactDropNames() {}

	public static boolean isMagicPath(String path) {
		return path != null && path.toLowerCase(java.util.Locale.ROOT).startsWith("magic.");
	}

	public static String label(String path) {
		if (!isMagicPath(path)) {
			return null;
		}
		try {
			if (Bukkit.getPluginManager() == null || Bukkit.getPluginManager().getPlugin("Magic") == null) {
				return fallback(path);
			}
			return ArtifactDropNamesMagic.label(path);
		} catch (Throwable ignored) {
			return fallback(path);
		}
	}

	private static String fallback(String path) {
		String rest = path.substring("magic.".length()).trim();
		if (rest.isEmpty() || rest.equalsIgnoreCase("artifact")) {
			return name(null, null);
		}
		if (!rest.startsWith("(") || !rest.endsWith(")") || rest.length() < 2) {
			return name(null, null);
		}
		String rarityId = null;
		String elementId = null;
		for (String token : rest.substring(1, rest.length() - 1).split(";")) {
			String part = token.trim();
			int eq = part.indexOf('=');
			String key = (eq < 0 ? part : part.substring(0, eq)).trim();
			String value = eq < 0 ? null : part.substring(eq + 1).trim();
			if (key.equalsIgnoreCase("rarity") && value != null && !value.isBlank()) {
				rarityId = value;
			} else if ((key.equalsIgnoreCase("primary") || key.equalsIgnoreCase("element"))
					&& value != null && !value.isBlank()) {
				elementId = value;
			} else if (eq < 0 && !key.isEmpty() && !key.equalsIgnoreCase("rarity")) {
				elementId = key;
			}
		}
		String rarityName = rarityId == null ? null : WordUtils.capitalize(rarityId.replace('_', ' '));
		String elementName = elementId == null ? null : WordUtils.capitalize(elementId.replace('_', ' '));
		return name(rarityName, elementName);
	}

	/** What a drop is called that gives any artifact of a rarity, an element, both or neither. */
	static String name(String rarity, String element) {
		if (rarity != null && element != null) {
			return Texts.plain("artifact.exact", Arg.text("rarity", rarity), Arg.text("element", element));
		}
		String kind = rarity != null ? rarity : element;
		return kind == null ? Texts.plain("artifact.random") : Texts.plain("artifact.random-of", Arg.text("kind", kind));
	}
}
