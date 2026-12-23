package net.tfminecraft.dowsing.utils;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.function.Function;
import java.util.function.Consumer;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Hopper;
import org.bukkit.entity.Item;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import net.tfminecraft.dowsing.Texts;
import net.tfminecraft.dowsing.objects.Node;
import net.tfminecraft.tlibs.feedback.Arg;

public class ItemDropper {
	private static final Set<String> unavailableRewardsLogged = new HashSet<>();
	private final Function<String, ItemStack> itemFactory;
	private final Consumer<String> warning;

	public ItemDropper() {
		this(new ItemCreator()::getItemFromPath, message -> org.bukkit.Bukkit.getLogger().warning(message));
	}

	ItemDropper(Function<String, ItemStack> itemFactory, Consumer<String> warning) {
		this.itemFactory = itemFactory;
		this.warning = warning;
	}

	/**
	 * Delivers output into the hopper above the node when one is present, so blocks
	 * above the hopper cannot trap and despawn it. Output that does not fit spills on
	 * top of the hopper and the guild is warned. Returns false when a configured reward
	 * cannot be created, so the cycle can retry instead of losing items.
	 */
	public boolean dropItems(Node n) {
		Map<String, Integer> pending = n.getPendingResult();
		boolean retained = pending != null && !pending.isEmpty();
		Map<String, ItemStack> items = new HashMap<>();
		for(String key : retained ? pending.keySet() : n.getCompleteDrop().keySet()) {
			if(key.equalsIgnoreCase("nothing")) continue;
			ItemStack item = itemFactory.apply(key);
			if(item == null) {
				if(unavailableRewardsLogged.add(key)) {
					warning.accept("[Dowsing] Cannot complete node " + n.getId()
							+ ": reward item is unavailable: " + key);
				}
				return false;
			}
			unavailableRewardsLogged.remove(key);
			items.put(key, item);
		}
		Map<String, Integer> result = new HashMap<>();
		if(retained) {
			// A held cycle keeps its rolled output; retries must not reroll it.
			result = new LinkedHashMap<>(pending);
		} else {
			Double maxWeight = 0.0;
			for(String key : n.getCompleteDrop().keySet()) {
				maxWeight = maxWeight+n.getCompleteDrop().get(key);
			}
			int safety = 0;
			Integer dropped = 0;
			while(dropped < n.getYield() && safety < n.getYield() * 10) {
				safety++;
				Double random = Math.random();
				Double previous = 0.0;
				for(String key : n.getCompleteDrop().keySet()) {
					if(maxWeight <= 0) {
						maxWeight = 1.0;
					}
					Double chance = n.getCompleteDrop().get(key) / maxWeight;
					Double max = previous+chance;
					if(random <= max && random > previous) {
						dropped++;
						if(!key.equalsIgnoreCase("nothing")) {
							result.merge(key, 1, Integer::sum);
						}
						break;
					}
					previous = max;
				}
			}
		}
		n.update();
		Location loc = n.getLoc().clone().add(0.5, 2, 0.5);
		Block above = n.getLoc().clone().add(0, 1, 0).getBlock();
		if(above != null && above.getType() == Material.HOPPER && above.getState() instanceof Hopper hopper) {
			// Filled through the snapshot and written back, which marks the chunk changed. Filling the
			// live inventory did not, so output the hopper could not pass on was gone after the chunk
			// unloaded or the server restarted.
			Map<String, Integer> delivered = new HashMap<>();
			int spilled = deliverToHopper(hopper.getSnapshotInventory(), items, result, loc, delivered);
			if(!hopper.update(false, false)) {
				// The hopper went away in the meantime: what was meant for it goes on top instead.
				for(Map.Entry<String, Integer> entry : delivered.entrySet()) {
					dropLoose(loc, items.get(entry.getKey()), entry.getValue());
				}
			}
			if(spilled > 0) warnSpill(n, above, spilled);
		} else {
			for(Map.Entry<String, Integer> entry : result.entrySet()) {
				dropLoose(loc, items.get(entry.getKey()), entry.getValue());
			}
		}
		n.setPendingResult(null);
		n.setLastResult(result);
		return true;
	}
	/**
	 * Fills the hopper with what fits and spills the rest on top of it, where the hopper
	 * can still pull it in as it drains. Returns how many items spilled.
	 */
	private int deliverToHopper(Inventory inventory, Map<String, ItemStack> items, Map<String, Integer> result, Location loc,
			Map<String, Integer> deliveredByKey) {
		int delivered = 0;
		int spilled = 0;
		for(Map.Entry<String, Integer> entry : result.entrySet()) {
			ItemStack stack = items.get(entry.getKey()).clone();
			stack.setAmount(entry.getValue());
			int left = 0;
			for(ItemStack leftover : inventory.addItem(stack).values()) {
				left += leftover.getAmount();
			}
			dropLoose(loc, items.get(entry.getKey()), left);
			delivered += entry.getValue() - left;
			if(entry.getValue() > left) deliveredByKey.put(entry.getKey(), entry.getValue() - left);
			spilled += left;
		}
		if(delivered > 0) loc.getWorld().playSound(loc, Sound.ENTITY_ITEM_PICKUP, 0.5f, 1f);
		return spilled;
	}
	/** Drops full stacks with one sound, so a large overflow does not spawn an entity per item. */
	private void dropLoose(Location loc, ItemStack item, int amount) {
		if(amount <= 0) return;
		int max = Math.max(1, item.getMaxStackSize());
		for(int left = amount; left > 0; left -= max) {
			ItemStack stack = item.clone();
			stack.setAmount(Math.min(max, left));
			Item e = loc.getWorld().dropItem(loc, stack);
			e.setVelocity(new Vector());
		}
		loc.getWorld().playSound(loc, Sound.ENTITY_ITEM_PICKUP, 0.5f, 1f);
	}
	private void warnSpill(Node n, Block hopper, int spilled) {
		String where = hopper.getX() + ", " + hopper.getY() + ", " + hopper.getZ();
		String count = spilled + (spilled == 1 ? " item" : " items");
		warning.accept("[Dowsing] Node " + n.getId() + " spilled " + count + " past its full hopper at " + where);
		n.notifyGuild(spilled == 1 ? "node.spilled-one" : "node.spilled",
				Texts.name("resource", n.getBlock().getResource()), Arg.text("place", where), Arg.text("count", spilled));
		n.notifyGuild("node.hopper-tip");
	}
	public void dropItem(Location loc, String path, Boolean noV) {
		ItemCreator ic = new ItemCreator();
		ItemStack item = ic.getItemFromPath(path);
		if(item == null) return;
		Item e = loc.getWorld().dropItem(loc, item);
		if(noV) e.setVelocity(new Vector());
	}
}
