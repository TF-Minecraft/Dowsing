package net.tfminecraft.dowsing.managers;

import java.io.IOException;
import java.util.HashMap;
import java.util.Collection;

import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

import dev.lone.itemsadder.api.CustomFurniture;
import io.lumine.mythic.lib.api.item.NBTItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.tfminecraft.dowsing.Cache;
import net.tfminecraft.dowsing.Texts;
import net.tfminecraft.dowsing.utils.Database;
import net.tfminecraft.tlibs.feedback.Arg;

public class ResourceManager implements Listener{
	Database db = new Database();
	public HashMap<Player, Long> cooldown = new HashMap<>();
	@EventHandler
	public void dowsingEvent(PlayerInteractEvent e) throws NumberFormatException, IOException {
		if(!(e.getAction().equals(Action.RIGHT_CLICK_AIR) || e.getAction().equals(Action.RIGHT_CLICK_BLOCK))) return;
		Player p = e.getPlayer();
		if(cooldown.containsKey(p)) {
			if(cooldown.get(p) > System.currentTimeMillis()) {
				return;
			}
		}
		cooldown.put(p, System.currentTimeMillis() + (100));
		ItemStack item = p.getInventory().getItemInMainHand();
		NBTItem nbt = NBTItem.get(item);
		if(nbt.hasType() == false) return;
		String dowsingType = Cache.dowsingStick.split("\\.")[0];
		String dowsingId = Cache.dowsingStick.split("\\.")[1];
		if(!(nbt.getType().equalsIgnoreCase(dowsingType) && nbt.getString("MMOITEMS_ITEM_ID").equalsIgnoreCase(dowsingId))) return;
		if(!Cache.naturalYieldEnabled) {
			Texts.send(p, "dowsing.no-stir");
			return;
		}
		if(db.hasResource(p.getLocation().getChunk())) {
			String resource = db.getResource(p.getLocation().getChunk()).split("\\.")[0];
			Integer yield = Integer.parseInt(db.getResource(p.getLocation().getChunk()).split("\\.")[1]);
			NamedTextColor color = NamedTextColor.DARK_RED;
			if(yield > 1) color = NamedTextColor.RED;
			if(yield > 3) color = NamedTextColor.YELLOW;
			if(yield > 5) color = NamedTextColor.GREEN;
			if(yield > 7) color = NamedTextColor.DARK_GREEN;
			Texts.send(p, "dowsing.found", Arg.text("resource", resource.replace("_", " ")),
					Arg.component("yield", Component.text(yield, color)));
		} else {
			Texts.send(p, "dowsing.nothing");
		}
	}
	public Boolean clickedIsFurniture( Block b, String station) {
		Collection<Entity> nearbyEntities = b.getWorld().getNearbyEntities(b.getLocation(), 0.2, 0.2, 0.2);
		for(Entity a : b.getWorld().getEntities()){
            if(nearbyEntities.contains(a)){
            	CustomFurniture f = CustomFurniture.byAlreadySpawned(a);
                if(f != null) {
                	if((f.getNamespace()+":"+f.getId()).equalsIgnoreCase(station)) {
                		return true;
                	}
                }
            }
        }
		return false;
	}
}
