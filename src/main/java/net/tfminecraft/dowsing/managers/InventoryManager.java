package net.tfminecraft.dowsing.managers;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.WordUtils;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import dev.lone.itemsadder.api.CustomStack;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.tfminecraft.dowsing.Cache;
import net.tfminecraft.dowsing.Texts;
import net.tfminecraft.dowsing.objects.Node;
import net.tfminecraft.dowsing.objects.NodeSlot;
import net.tfminecraft.dowsing.objects.NodeType;
import net.tfminecraft.dowsing.objects.ProductionMethod;
import net.tfminecraft.dowsing.managers.NodeMenu.Kind;
import net.tfminecraft.dowsing.utils.Database;
import net.tfminecraft.dowsing.utils.ItemCreator;
import net.tfminecraft.simplefactions.guild.Guild;
import net.tfminecraft.simplefactions.utils.Permissions;
import net.tfminecraft.tlibs.feedback.Arg;

public class InventoryManager {
	ItemCreator ic = new ItemCreator();
	public void nodeView(Player player, Node n) {
		Inventory i = new NodeMenu(Kind.NODE, Texts.title("menu.node", resource(n))).getInventory();
		i.setItem(9, createMainItem(n, n.getCurrentType(), false));
		for(NodeSlot ns : n.getCurrentType().getSlots()) {
			ns.getActivePm().setMenuItem(ic.updateMenuItem(n, ns.getActivePm()));
			i.setItem(ns.getSlot(), ns.getActivePm().getMenuItem());
		}
		if(n.getNaturalYield() > 0) {
			i.setItem(0, ic.createNaturalYieldItem(n));
		}
		if(n.getBlock().isTransferable()) i.setItem(6, createTransferItem());
		i.setItem(8, createUpgrade(n));
		i.setItem(26, createDowngrade(n));
		if(NodeManager.canPurchaseCapacity(n.getGuild())) {
			i.setItem(24, createCapacityButton(n));
		}
		i.setItem(15, createGlobe(n));
		i.setItem(16, createCycle(n));
		i.setItem(17, createStatus(n));
		if(n.getBlock().isBreakable() || Permissions.isAdmin(player)) i.setItem(18, createDeleteButton());
		fillEmpty(i);
		player.openInventory(i);
	}
	public void slotView(Player player, Node n, NodeSlot slot) {
		NodeMenu menu = new NodeMenu(Kind.SLOT, Texts.title("menu.slot", resource(n),
				Arg.text("slot", WordUtils.capitalize(slot.getId().replace("_", " ")))));
		Inventory i = menu.getInventory();
		for(int y = 0; y<slot.getPms().size(); y++) {
			ProductionMethod pm = slot.getPms().get(y);
			pm.setMenuItem(ic.updateMenuItem(n, pm));
			ItemStack item = pm.getMenuItem();
			if(pm.getId().equalsIgnoreCase(slot.getActivePm().getId())) {
				item = new ItemStack(item);
				ItemMeta m = item.getItemMeta();
				m.addEnchant(Enchantment.UNBREAKING, 1, false);
				m.addItemFlags(ItemFlag.HIDE_ENCHANTS);
				addLore(m, "menu.selected");
				item.setItemMeta(m);
			}
			i.setItem(y, item);
			menu.offer(y, pm.getId());
		}
		i.setItem(26, createBackButton());
		fillEmpty(i);
		player.openInventory(i);
	}
	public void typeView(Player player, Node n) {
		NodeMenu menu = new NodeMenu(Kind.TYPE, Texts.title("menu.types", resource(n)));
		Inventory i = menu.getInventory();
		for(int y = 0; y<n.getBlock().getTypes().size(); y++) {
			NodeType t = n.getBlock().getTypes().get(y);
			ItemStack item = createMainItem(n, t, true);
			if(Cache.naturalYieldEnabled) {
				Database db = new Database();
				try {
					if(db.hasResource(n.getLoc().getChunk())) {
						String resource = db.getResource(n.getLoc().getChunk()).split("\\.")[0];
						if(t.getResource().equalsIgnoreCase(resource)) {
							item = new ItemStack(item);
							ItemMeta m = item.getItemMeta();
							addLore(m, "menu.natural-yield-here");
							item.setItemMeta(m);
						}
					}
				} catch (IllegalArgumentException | IOException e) {
					// TODO Auto-generated catch block
					e.printStackTrace();
				}
			}
			if(t.getId().equalsIgnoreCase(n.getCurrentType().getId())) {
				item = new ItemStack(item);
				ItemMeta m = item.getItemMeta();
				m.addEnchant(Enchantment.UNBREAKING, 1, false);
				m.addItemFlags(ItemFlag.HIDE_ENCHANTS);
				addLore(m, "menu.selected");
				item.setItemMeta(m);
			}
			if(t.getBiomes().size() > 0) {
				item = new ItemStack(item);
				ItemMeta m = item.getItemMeta();
				addLore(m, "menu.only-in");
				List<Component> lore = loreOf(m);
				for(String biome : t.getBiomes()) {
					lore.addAll(Texts.lore("menu.only-in-biome", Arg.text("biome", WordUtils.capitalize(biome.toLowerCase().replace("_", " ")))));
				}
				m.lore(lore);
				item.setItemMeta(m);
			}
			item = new ItemStack(item);
			ItemMeta m = item.getItemMeta();
			List<Component> lore = loreOf(m);
			lore.add(Component.empty());
			m.lore(lore);
			item.setItemMeta(m);
			i.setItem(y, item);
			menu.offer(y, t.getId());
		}
		i.setItem(26, createBackButton());
		fillEmpty(i);
		player.openInventory(i);
	}
	public void confirmView(Player player) {
		Inventory i = new NodeMenu(Kind.CONFIRM, Texts.title("menu.confirm")).getInventory();
		i.setItem(11, createItemStack(Material.GREEN_CONCRETE, Texts.button("confirm")));
		i.setItem(15, createItemStack(Material.RED_CONCRETE, Texts.button("cancel")));
		fillEmpty(i);
		player.openInventory(i);
	}
	public void updateNodeView(Player p, Node n, Inventory i) {
		if(i.getSize() < 27) return;
		i.setItem(9, createMainItem(n, n.getCurrentType(), false));
		for(NodeSlot ns : n.getCurrentType().getSlots()) {
			ns.getActivePm().setMenuItem(ic.updateMenuItem(n, ns.getActivePm()));
			i.setItem(ns.getSlot(), ns.getActivePm().getMenuItem());
		}
		if(n.getNaturalYield() > 0) {
			i.setItem(0, ic.createNaturalYieldItem(n));
		} else {
			i.setItem(0, new ItemStack(Material.AIR, 1));
		}
		i.setItem(8, createUpgrade(n));
		i.setItem(26, createDowngrade(n));
		i.setItem(15, createGlobe(n));
		if(NodeManager.canPurchaseCapacity(n.getGuild())) {
			i.setItem(24, createCapacityButton(n));
		} else {
			i.setItem(24, null);
		}
		i.setItem(16, createCycle(n));
		i.setItem(17, createStatus(n));
		i.setItem(18, n.getBlock().isBreakable() || Permissions.isAdmin(p) ? createDeleteButton() : null);
		fillEmpty(i);
	}
	private static Arg resource(Node n) {
		return Texts.titleName("resource", n.getBlock().getResource());
	}
	/** Adds a text below what the item already says, with an empty line between them. */
	private static void addLore(ItemMeta m, String key) {
		List<Component> lore = loreOf(m);
		lore.add(Component.empty());
		lore.addAll(Texts.lore(key));
		m.lore(lore);
	}
	/** What the item says so far, which is nothing when the server silenced all of it. */
	private static List<Component> loreOf(ItemMeta m) {
		return m.hasLore() ? new ArrayList<>(m.lore()) : new ArrayList<>();
	}
	private void fillEmpty(Inventory i) {
		for(int slot = 0; slot < i.getSize(); slot++) {
			if(i.getItem(slot) == null) {
				i.setItem(slot, createItemStack(Material.GRAY_STAINED_GLASS_PANE, Component.text(" ")));
			}
		}
	}
	public ItemStack createItemStack(Material m, Component name) {
		ItemStack i = new ItemStack(m, 1);
		ItemMeta meta = i.getItemMeta();
		meta.displayName(name);
		i.setItemMeta(meta);
		return i;
	}
	public ItemStack createMainItem(Node n, NodeType t, boolean gui) {
		ItemStack i = ic.createTypeItemNode(n, t, gui);
		return i;
	}
	ItemStack createTransferItem() {
		ItemStack i = new ItemStack(Material.PAPER, 1);
		ItemMeta m = i.getItemMeta();
		m.displayName(Texts.item("menu.transfer"));
		m.lore(Texts.lore("menu.transfer-lore"));
		i.setItemMeta(m);
		return i;
	}

	ItemStack createGlobe(Node n) {
		Guild g = n.getGuild();
		ItemStack i = getItemsAdderItem("mcicons:icon_web");
		ItemMeta m = i.getItemMeta();
		m.displayName(Texts.item("owner.name", Arg.text("guild", g.getName())));
		List<Component> lore = new ArrayList<>(Texts.lore("owner.leader",
				Arg.text("leader", net.tfminecraft.simplefactions.identity.Members.display(g.getLeader()))));
		int nodes = NodeManager.getNodeAmount(g);
		int capacity = n.getCapacity();
		lore.addAll(Texts.lore(nodes < capacity ? "owner.nodes-below" : nodes == capacity ? "owner.nodes-full" : "owner.nodes-over",
				Arg.text("nodes", nodes), Arg.text("capacity", capacity)));
		lore.addAll(Texts.lore("owner.multiplier", Arg.text("multiplier", n.getMultiplier())));
		if(n.getCostIncrease() > 1.0) {
			lore.addAll(Texts.lore("owner.increase", Arg.text("percent", (n.getCostIncrease()-1.0)*100)));
		}
		m.lore(lore);
		i.setItemMeta(m);
		return i;
	}
	ItemStack createCapacityButton(Node n) {
		ItemStack i = createItemStack(Material.NETHER_STAR, Texts.item("menu.capacity"));
		ItemMeta m = i.getItemMeta();
		m.lore(Texts.lore("menu.capacity-lore", Arg.text("cost", n.getNodeCapacityCost())));
		i.setItemMeta(m);
		return i;
	}
	ItemStack createBackButton() {
		ItemStack i = getItemsAdderItem("mcicons:icon_cancel");
		ItemMeta m = i.getItemMeta();
		m.displayName(Texts.button("back"));
		i.setItemMeta(m);
		return i;
	}
	ItemStack createDeleteButton() {
		ItemStack i = getItemsAdderItem("mcicons:icon_cancel");
		ItemMeta m = i.getItemMeta();
		m.displayName(Texts.item("menu.delete"));
		m.lore(Texts.lore("menu.delete-lore"));
		i.setItemMeta(m);
		return i;
	}
	ItemStack createCycle(Node n) {
		ItemStack i = getItemsAdderItem("mcicons:icon_refresh");
		ItemMeta m = i.getItemMeta();
		m.displayName(Texts.item("cycle.name"));
		List<Component> lore = new ArrayList<>(Texts.lore("cycle.extracted"));
		if(n.getLastResult().size() == 0) {
			lore.addAll(Texts.lore("cycle.nothing"));
		} else {
			for(String s : n.getLastResult().keySet()) {
				s = s+"("+n.getLastResult().get(s)+")";
				lore.addAll(ic.getFormattedCost(s, 1));
			}
		}
		m.lore(lore);
		i.setItemMeta(m);
		return i;
	}
	private static Component efficiency(double efficiency) {
		NamedTextColor color;

		if (efficiency < 20) {
			color = NamedTextColor.DARK_RED;
		} else if (efficiency < 40) {
			color = NamedTextColor.RED;
		} else if (efficiency < 60) {
			color = NamedTextColor.YELLOW;
		} else if (efficiency < 80) {
			color = NamedTextColor.GREEN;
		} else {
			color = NamedTextColor.DARK_GREEN;
		}

		return Component.text(String.format("%.2f%%", efficiency), color);
	}
	ItemStack createStatus(Node n) {
		ItemStack i = new ItemStack(Material.LIME_STAINED_GLASS_PANE, 1);
		if(!n.getIsActive()) {
			i.setType(Material.RED_STAINED_GLASS_PANE);
			ItemMeta m = i.getItemMeta();
			m.displayName(Texts.item("status.inactive"));
			if(n.hasPendingRefund()) {
				m.displayName(Texts.item("status.retry-refund"));
				List<Component> lore = new ArrayList<>(n.getErrors());
				lore.addAll(Texts.lore("status.retry-refund-lore"));
				m.lore(lore);
			} else if(n.getErrors().size() > 0) {
				m.lore(n.getErrors());
			}
			i.setItemMeta(m);
		} else {
			ItemMeta m = i.getItemMeta();
			m.displayName(Texts.item("status.active"));
			m.lore(Texts.lore("status.active-lore", Arg.text("output", ic.formatTime(n.getTimeLeft())),
					Arg.text("input", ic.formatTime(Cache.cycleLength-n.getCycleTime())),
					Arg.component("efficiency", efficiency(n.getEfficiency()))));
			i.setItemMeta(m);
		}
		return i;
	}
	ItemStack createUpgrade(Node n) {
		ItemStack i = getItemsAdderItem("mcicons:icon_up_gray");
		ItemMeta m = i.getItemMeta();
		m.displayName(Texts.item("level.name", Arg.text("level", n.getLevel())));
		List<Component> lore = new ArrayList<>();
		if(n.getLevel() < n.getCurrentType().getMaxLevel()) {
			Double cost = n.getCurrentType().getLevels().get(n.getLevel()).getCost();
			cost = cost*n.getCostIncrease();
			lore.addAll(Texts.lore("level.upgrade", Arg.text("level", n.getLevel()+1), Arg.text("cost", cost)));
		} else {
			lore.addAll(Texts.lore("level.highest"));
		}
		lore.addAll(ic.getUpgradeDownGradeFormatted(n, "upgrade"));
		if(n.getLevel() < n.getCurrentType().getMaxLevel()) {
			lore.addAll(Texts.lore("level.click-upgrade"));
		}
		m.lore(lore);
		i.setItemMeta(m);
		return i;
	}
	ItemStack createDowngrade(Node n) {
		ItemStack i = getItemsAdderItem("mcicons:icon_down_gray");
		ItemMeta m = i.getItemMeta();
		m.displayName(Texts.item("level.name", Arg.text("level", n.getLevel())));
		List<Component> lore = new ArrayList<>();
		if(n.getLevel() > 1) {
			lore.addAll(Texts.lore("level.downgrade", Arg.text("level", n.getLevel()-1)));
			lore.addAll(Texts.lore("level.refund", Arg.text("refund", n.getCurrentType().getLevels().get(n.getLevel()-1).getCost()*Cache.refundPercentage),
					Arg.text("percent", Cache.refundPercentage*100)));
		} else {
			lore.addAll(Texts.lore("level.lowest"));
		}
		lore.addAll(ic.getUpgradeDownGradeFormatted(n, "downgrade"));
		if(n.getLevel() > 1) {
			lore.addAll(Texts.lore("level.click-downgrade"));
		}
		m.lore(lore);
		i.setItemMeta(m);
		return i;
	}
	public ItemStack getItemsAdderItem(String path) {
		CustomStack stack = CustomStack.getInstance(path);
		if(stack != null) {
			ItemStack i = stack.getItemStack();
			return i;
		}
		return null;
	}
}
