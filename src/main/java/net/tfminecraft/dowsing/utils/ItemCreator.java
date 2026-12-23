package net.tfminecraft.dowsing.utils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.apache.commons.lang.WordUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import net.kyori.adventure.text.Component;
import net.tfminecraft.dowsing.Cache;
import net.tfminecraft.dowsing.Texts;
import net.tfminecraft.dowsing.objects.Level;
import net.tfminecraft.dowsing.objects.Node;
import net.tfminecraft.dowsing.objects.NodeType;
import net.tfminecraft.dowsing.objects.ProductionMethod;
import net.tfminecraft.simplefactions.utils.Formatter;
import net.tfminecraft.tlibs.TLibs;
import net.tfminecraft.tlibs.feedback.Arg;
import net.tfminecraft.tlibs.objects.api.subapi.StringFormatter;

@SuppressWarnings("deprecation") // Existing item definitions and providers expose legacy ItemMeta text.
public class ItemCreator {
	private static final Set<String> loggedInvalidPaths = new HashSet<>();

	public static void clearInvalidPathWarnings() {
		loggedInvalidPaths.clear();
	}

	public ItemStack getItemFromPath(String s) {
		if (s == null || s.isBlank()) {
			return null;
		}
		try {
			// TLibs turns a path type nobody registered into dirt, so a c. drop needs Cooking loaded.
			if (s.regionMatches(true, 0, "c.", 0, 2) && TLibs.getItemAPI().getPathHandler("c") == null) {
				if (loggedInvalidPaths.add(s)) {
					Bukkit.getLogger().warning("[Dowsing] Item path needs Cooking, which is not loaded: " + s);
				}
				return null;
			}
			return TLibs.getItemAPI().getCreator().getItemFromPath(s);
		} catch (RuntimeException e) {
			if (loggedInvalidPaths.add(s)) {
				Bukkit.getLogger().warning("[Dowsing] Invalid item path: " + s + " (" + e.getMessage() + ")");
			}
			return null;
		}
	}
	public ItemStack createMenuItem(ConfigurationSection config, List<String> effects, List<String> cost, String prerequisite) {
		String path = config.getString("material");
		ItemStack i = getItemFromPath(path);
		if(i == null) {
			i = new ItemStack(Material.DIRT, 1);
		} else {
			i = i.clone();
		}
		ItemMeta m = i.getItemMeta();
		if(config.contains("model_data")) {
			m.setCustomModelData(config.getInt("model_data"));
		}
		m.setDisplayName(config.getString("name"));
		List<Component> lore = new ArrayList<>();
		addEffects(lore, effects);
		addCost(lore, cost, 1);
		addPrerequisite(lore, prerequisite);
		if(Cache.efficiencyLossPM > 0) {
			lore.add(Component.empty());
			lore.addAll(Texts.lore("stats.efficiency-loss", Arg.text("percent", Cache.efficiencyLossPM)));
		}
		m.lore(lore);
		i.setItemMeta(m);
		return i;
	}
	public ItemStack updateMenuItem(Node n, ProductionMethod pm) {
		ItemStack i = pm.getMenuItem();
		ItemMeta m = i.getItemMeta();
		List<Component> lore = new ArrayList<>();
		addEffects(lore, pm.getEffects(), n.getNaturalYield() < 1);
		addCost(lore, pm.getInputs(), n.getMultiplier());
		addPrerequisite(lore, pm.getPrerequisite());
		m.lore(lore);
		i.setItemMeta(m);
		return i;
	}
	private void addEffects(List<Component> lore, List<String> effects) {
		addEffects(lore, effects, false);
	}
	private void addEffects(List<Component> lore, List<String> effects, boolean skipExtraction) {
		if(effects.isEmpty()) lore.addAll(Texts.lore("stats.no-effects"));
		for(String s : effects) {
			if(skipExtraction && s.contains("extraction")) continue;
			lore.addAll(getFormattedEffect(s));
		}
	}
	private void addCost(List<Component> lore, List<String> cost, Integer multiplier) {
		lore.addAll(Texts.lore(cost.isEmpty() ? "stats.no-cost" : "stats.cost"));
		for(String s : cost) {
			lore.addAll(getFormattedCost(s, multiplier));
		}
	}
	private void addPrerequisite(List<Component> lore, String prerequisite) {
		if(prerequisite.equalsIgnoreCase("none")) return;
		lore.addAll(Texts.lore("stats.method-needed", Arg.text("method", WordUtils.capitalize(prerequisite.replace("_", " ")))));
	}
	public ItemStack createTypeItemConfig(ConfigurationSection config) {
		String path = config.getString("material");
		ItemStack i = getItemFromPath(path);
		if(i == null) {
			i = new ItemStack(Material.DIRT, 1);
		} else {
			i = i.clone();
		}
		ItemMeta m = i.getItemMeta();
		m.lore(List.of());
		i.setItemMeta(m);
		return i;
	}
	public ItemStack createTypeItemNode(Node n, NodeType t, boolean gui) {
		ItemStack i = t.getMenuItem();
		List<Component> lore = new ArrayList<>();
		ItemMeta m = i.getItemMeta();
		m.setDisplayName(t.getName());
		Arg time = Arg.text("time", formatTime(n.getModifiedTime()));
		if(!n.getModifiedTime().equals(t.getTimer())) {
			lore.addAll(Texts.lore("stats.time-changed", time, Arg.text("base", formatTime(t.getTimer()))));
		} else {
			lore.addAll(Texts.lore("stats.time", time));
		}
		lore.addAll(Texts.lore("stats.output", Arg.text("yield", n.getYield())));
		Formatter format = new Formatter();
		lore.addAll(Texts.lore("stats.total-upkeep", Arg.text("upkeep", format.formatDouble(n.getDailyUpkeep()))));
		lore.addAll(Texts.lore("stats.drops"));
		Double maxWeight = 0.0;
		for(String s : n.getCompleteDrop().keySet()) {
			Double amount = n.getCompleteDrop().get(s);
			maxWeight = maxWeight+amount;
		}
		for(String s : n.getCompleteDrop().keySet()) {
			lore.addAll(getFormattedDrop(s, n.getCompleteDrop().get(s), maxWeight));
		}
		if(gui & Cache.efficiencyLossType > 0) {
			lore.add(Component.empty());
			lore.addAll(Texts.lore("stats.efficiency-loss", Arg.text("percent", Cache.efficiencyLossType)));
		}
		m.lore(lore);
		i.setItemMeta(m);
		return i;
	}
	public ItemStack createNaturalYieldItem(Node n) {
		ItemStack i = new ItemStack(Material.EMERALD, 1);
		ItemMeta m = i.getItemMeta();
		NodeType t = n.getCurrentType();
		m.displayName(Texts.item("land.name", Arg.text("yield", n.getNaturalYield()),
				Arg.text("resource", WordUtils.capitalize(t.getResource()))));
		m.lore(Texts.lore("land.lore", Arg.text("extraction", n.getExtraction()), Arg.text("yield", n.getNaturalYield()),
				Arg.text("time", t.getTimeNaturalYield()), Arg.text("needed", t.getYieldNaturalYield())));
		i.setItemMeta(m);
		return i;
	}
	public List<Component> getUpgradeDownGradeFormatted(Node n, String type) {
		List<Component> list = new ArrayList<>();
		Level cLvl = n.getCurrentType().getLevels().get(n.getLevel()-1);
		Level nLvl = null;
		if(type.equalsIgnoreCase("upgrade") && n.getLevel() < n.getCurrentType().getLevels().size()) {
			nLvl = n.getCurrentType().getLevels().get(n.getLevel());
		} else if(type.equalsIgnoreCase("downgrade") && n.getLevel() > 1) {
			nLvl = n.getCurrentType().getLevels().get(n.getLevel()-2);
		} else {
			nLvl = cLvl;
		}
		Integer oldYield = 0;
		Double oldYieldPercent = 0.0;
		Double oldPrestige = 0.0;
		Integer oldExtraction = 0;
		Double oldTime = 0.0;
		Double oldUpkeep = 0.0;
		for(String s : cLvl.getEffects()) {
			String t = s.split("\\(")[0];
			if(t.equalsIgnoreCase("yield")) {
				oldYield = Integer.parseInt(s.split("\\(")[1].replace(")", ""));
			} else if(t.equalsIgnoreCase("yield_percent")) {
				oldYieldPercent = Double.parseDouble(s.split("\\(")[1].replace(")", ""));
			} else if(t.equalsIgnoreCase("time_modifier")) {
				oldTime = Double.parseDouble(s.split("\\(")[1].replace(")", ""));
			} else if(t.equalsIgnoreCase("prestige")) {
				oldPrestige = Double.parseDouble(s.split("\\(")[1].replace(")", ""));
			} else if(t.equalsIgnoreCase("extraction")) {
				oldExtraction = Integer.parseInt(s.split("\\(")[1].replace(")", ""));
			} else if(t.equalsIgnoreCase("upkeep")) {
				oldUpkeep = Double.parseDouble(s.split("\\(")[1].replace(")", ""));
			}
		}
		Integer newYield = 0;
		Double newYieldPercent = 0.0;
		Double newPrestige = 0.0;
		Integer newExtraction = 0;
		Double newTime = 0.0;
		Double newUpkeep = 0.0;
		for(String s : nLvl.getEffects()) {
			String t = s.split("\\(")[0];
			if(t.equalsIgnoreCase("yield")) {
				newYield = Integer.parseInt(s.split("\\(")[1].replace(")", ""));
			} else if(t.equalsIgnoreCase("yield_percent")) {
				newYieldPercent = Double.parseDouble(s.split("\\(")[1].replace(")", ""));
			}
			if(t.equalsIgnoreCase("time_modifier")) {
				newTime = Double.parseDouble(s.split("\\(")[1].replace(")", ""));
			} else if(t.equalsIgnoreCase("prestige")) {
				newPrestige = Double.parseDouble(s.split("\\(")[1].replace(")", ""));
			} else if(t.equalsIgnoreCase("extraction")) {
				newExtraction = Integer.parseInt(s.split("\\(")[1].replace(")", ""));
			} else if(t.equalsIgnoreCase("upkeep")) {
				newUpkeep = Double.parseDouble(s.split("\\(")[1].replace(")", ""));
			}
		}
		if(newPrestige > 0 || oldPrestige > 0) {
			list.addAll(compare("stats.prestige", oldPrestige, newPrestige, formatYieldPercent(oldPrestige), formatYieldPercent(newPrestige), true));
		}
		list.addAll(compare("stats.base-yield", oldYield, newYield, oldYield.toString(), newYield.toString(), true));
		if(Double.compare(newYieldPercent, 0.0) != 0 || Double.compare(oldYieldPercent, 0.0) != 0) {
			list.addAll(compare("stats.yield", oldYieldPercent, newYieldPercent, formatYieldPercent(oldYieldPercent)+"%", formatYieldPercent(newYieldPercent)+"%", true));
		}
		if((newExtraction > 0 || oldExtraction > 0) && n.getNaturalYield() > 0) {
			list.addAll(compare("stats.extraction", oldExtraction, newExtraction, oldExtraction.toString(), newExtraction.toString(), true));
		}
		if(newUpkeep > 0 || oldUpkeep > 0) {
			list.addAll(compare("stats.upkeep", oldUpkeep, newUpkeep, oldUpkeep+"d", newUpkeep+"d", false));
		}
		list.addAll(compare("stats.time-modifier", oldTime, newTime, formatTimeModifier(oldTime)+"%", formatTimeModifier(newTime)+"%", false));
		return list;
	}
	/** One value of this level and the next: green when the change helps the guild, red when it does not. */
	List<Component> compare(String key, double old, double now, String oldText, String nowText, boolean moreIsBetter) {
		if(Double.compare(old, now) == 0) return stat(key, "stats.same", oldText);
		return stat(key, now > old == moreIsBetter ? "stats.better" : "stats.worse",
				Texts.plain("stats.change", Arg.text("old", oldText), Arg.text("new", nowText)));
	}
	private static List<Component> stat(String key, String colour, String value) {
		return Texts.lore(key, Texts.part("value", colour, Arg.text("value", value)));
	}
	String formatTimeModifier(Double m) {
		String s = String.valueOf(m);
		if(m > 0) {
			s = "+"+m;
		}
		return s;
	}
	String formatYieldPercent(Double m) {
		if(m == null) {
			return "0";
		}
		if(m == Math.rint(m)) {
			return String.valueOf(m.intValue());
		}
		return String.valueOf(m);
	}
	public String formatTime(Integer time) {
		Integer remainder = time % 60;
		Integer hoursTime = time/60;
		Integer minutes = remainder % 60;
		String hours = String.valueOf(hoursTime);
		String mins = String.valueOf(minutes);
		String formattedTime = "";
		if(hoursTime > 0) {
			formattedTime = formattedTime+hours + "h ";
		}
		if(minutes > 0) {
			formattedTime = formattedTime + mins + "m ";
		}
		if(minutes == 0 && hoursTime == 0) {
			formattedTime = "0m";
		}
		return formattedTime.trim();
	}
	public List<Component> getFormattedDrop(String item, Double amount, Double maxWeight) {
		Formatter format = new Formatter();
		return Texts.lore("stats.drop", Texts.name("item", getItemName(item)),
				Arg.text("chance", format.formatDouble(amount/maxWeight*100)));
	}
	public List<Component> getFormattedEffect(String s){
		String type = s.split("\\(")[0];
		if(type.equalsIgnoreCase("add_drop")) {
			String[] drop = DropPaths.parseAddDropEffect(s);
			if(drop == null) {
				return Texts.lore("stats.other", Arg.text("effect", s));
			}
			Formatter format = new Formatter();
			return Texts.lore("stats.added-drop", Texts.name("item", getItemName(drop[0])),
					Arg.text("weight", format.formatDouble(Double.parseDouble(drop[1]))));
		}
		String effect = s.substring(s.indexOf('(') + 1, s.lastIndexOf(')'));
		if(type.equalsIgnoreCase("time_modifier")) {
			double amount = Double.parseDouble(effect);
			return stat("stats.time-modifier", amount > 0 ? "stats.worse" : "stats.better", formatTimeModifier(amount)+"%");
		} else if(type.equalsIgnoreCase("yield")) {
			int amount = Integer.parseInt(effect);
			return stat("stats.base-yield", amount > 0 ? "stats.better" : "stats.worse", signed(amount, String.valueOf(amount)));
		} else if(type.equalsIgnoreCase("yield_percent")) {
			double amount = Double.parseDouble(effect);
			return stat("stats.yield", amount > 0 ? "stats.better" : "stats.worse", signed(amount, formatYieldPercent(amount))+"%");
		} else if(type.equalsIgnoreCase("max_yield")) {
			return stat("stats.max-yield", "stats.same", String.valueOf(Integer.parseInt(effect)));
		} else if(type.equalsIgnoreCase("prestige")) {
			double amount = Double.parseDouble(effect);
			return stat("stats.prestige", amount > 0 ? "stats.same" : "stats.worse", signed(amount, formatYieldPercent(amount)));
		} else if(type.equalsIgnoreCase("extraction")) {
			int amount = Integer.parseInt(effect);
			return stat("stats.extraction", amount > 0 ? "stats.same" : "stats.worse", signed(amount, String.valueOf(amount)));
		} else if(type.equalsIgnoreCase("upkeep")) {
			Formatter format = new Formatter();
			return stat("stats.upkeep", "stats.same", format.formatDouble(Double.parseDouble(effect))+"d");
		}
		return Texts.lore("stats.other", Arg.text("effect", s));
	}
	private static String signed(double amount, String text) {
		return amount > 0 ? "+"+text : text;
	}
	public List<Component> getFormattedCost(String s, Integer m){
		String[] cost = DropPaths.parseStored(s);
		if(cost == null) {
			return Texts.lore("stats.other", Arg.text("effect", s));
		}
		Integer amount = Integer.parseInt(cost[1]);
		return Texts.lore("stats.cost-item", Texts.name("item", getItemName(cost[0])), Arg.text("amount", amount*m));
	}
	String getItemName(String path) {
		if(path == null || path.isBlank()) {
			return "";
		}
		if(path.equalsIgnoreCase("Nothing")) {
			return Texts.plain("stats.nothing");
		}
		if(ArtifactDropNames.isMagicPath(path)) {
			return ArtifactDropNames.label(path);
		}
		ItemStack item = getItemFromPath(path);
		if(item != null && item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
			return item.getItemMeta().getDisplayName();
		}
		String type = path.split("\\.")[0];
		if(type.equalsIgnoreCase("v") && path.split("\\.").length > 1) {
			return WordUtils.capitalize(path.split("\\.")[1].replace("_", " "));
		}
		if(item != null) {
			return StringFormatter.getVanillaName(item.getType());
		}
		return path;
	}
}
