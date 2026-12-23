package net.tfminecraft.dowsing.managers;

import java.util.HashMap;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import net.kyori.adventure.text.Component;
import net.tfminecraft.dowsing.DowsingMain;

/** Marks this plugin's menus, so clicks in them are recognised whatever their titles and buttons say. */
public final class NodeMenu implements InventoryHolder {

	public enum Kind { NODE, SLOT, TYPE, CONFIRM }

	private final Kind kind;
	private final Map<Integer, String> choices = new HashMap<>();
	private final Inventory inventory;

	NodeMenu(Kind kind, Component title) {
		this.kind = kind;
		this.inventory = DowsingMain.plugin.getServer().createInventory(this, 27, title);
	}

	/** The menu this inventory belongs to, or null when it is not one of ours. */
	public static NodeMenu of(Inventory inventory) {
		return inventory != null && inventory.getHolder(false) instanceof NodeMenu menu ? menu : null;
	}

	/** Closes every open one. What it offers may be gone once the configs are read again. */
	public static void closeAll() {
		for (Player player : Bukkit.getOnlinePlayers()) {
			if (of(player.getOpenInventory().getTopInventory()) != null) player.closeInventory();
		}
	}

	public boolean is(Kind kind) {
		return this.kind == kind;
	}

	/** Remembers which production method or node type a slot offers. */
	void offer(int slot, String id) {
		choices.put(slot, id);
	}

	/** The id of the production method or node type in a slot, or null. */
	public String choice(int slot) {
		return choices.get(slot);
	}

	@Override
	public Inventory getInventory() {
		return inventory;
	}
}
