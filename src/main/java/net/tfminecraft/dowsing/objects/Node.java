package net.tfminecraft.dowsing.objects;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntSupplier;

import org.apache.commons.lang.WordUtils;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;

import dev.lone.itemsadder.api.CustomFurniture;
import net.kyori.adventure.text.Component;
import net.tfminecraft.dowsing.Cache;
import net.tfminecraft.dowsing.DowsingMain;
import net.tfminecraft.dowsing.Texts;
import net.tfminecraft.dowsing.managers.NodeManager;
import net.tfminecraft.dowsing.utils.Database;
import net.tfminecraft.dowsing.utils.DropPaths;
import net.tfminecraft.dowsing.utils.ItemDropper;
import net.tfminecraft.dowsing.utils.NodeEngine;
import net.tfminecraft.simplefactions.guild.Guild;
import net.tfminecraft.simplefactions.api.SimpleFactionsApi;
import net.tfminecraft.simplefactions.identity.Members;
import net.tfminecraft.simplefactions.managers.FactionManager;
import net.tfminecraft.simplefactions.utils.Formatter;
import net.tfminecraft.simplefactions.utils.Permissions;
import net.tfminecraft.tlibs.feedback.Arg;

public class Node {
	UUID id;
	Guild guild;
	Boolean isActive;
	Location loc;
	Integer naturalYield;
	Integer level;
	NodeBlock block;
	Integer timeLeft;
	Integer cycleTime;
	Integer modifiedTime;
	Integer yield;
	Double yieldPercent;
	// Cap on items per cycle from max_yield effects; null means uncapped.
	Integer maxYield;
	Double wealthModifier;
	Double prestigeGain;
	NodeType currentType;
	Integer multiplier;
	Double costIncrease;
	Map<String, Integer> lastResult = new HashMap<>();
	Map<String, Integer> pendingResult;
	boolean broken;
	List<String> addedDrops = new ArrayList<String>();
	List<Component> errors = new ArrayList<>();
	Map<String, Double> completeDrop = new HashMap<>();
	Double timeModifier;
	Integer inputCounter;
	Integer extraction;
	Double upkeep;

	//Production Efficiency
	double efficiency = 0;

	public Double getUpkeep() {
		return upkeep;
	}
	public void setUpkeep(Double upkeep) {
		this.upkeep = upkeep;
	}
	/**
	 * Charged by the SimpleFactions daily settlement for each day the node is active. The
	 * over-capacity multiplier is worked out from the guild's current nodes and capacity,
	 * since members joining or capacity being bought does not refresh every node.
	 */
	public double getDailyUpkeep() {
		BigDecimal base = baseUpkeep();
		return dailyUpkeep(base, currentCostIncrease());
	}
	/**
	 * {@link #getDailyUpkeep()} with the guild's node count supplied by the caller, so a guild
	 * total counts its nodes once instead of once per node. Same steps in the same order: the
	 * base upkeep, then the guild, then the count, which is only asked for when the guild resolves.
	 */
	public double getDailyUpkeep(IntSupplier nodeAmount) {
		BigDecimal base = baseUpkeep();
		if(resolveGuild() == null) return dailyUpkeep(base, storedCostIncrease());
		return dailyUpkeep(base, costIncreaseFor(nodeAmount.getAsInt(), getCapacity()));
	}
	private BigDecimal baseUpkeep() {
		return BigDecimal.valueOf(upkeep == null ? 0.0 : upkeep);
	}
	private static double dailyUpkeep(BigDecimal base, double costIncrease) {
		return base.multiply(BigDecimal.valueOf(costIncrease))
				.setScale(2, RoundingMode.HALF_UP)
				.doubleValue();
	}
	double currentCostIncrease() {
		if(resolveGuild() == null) return storedCostIncrease();
		return costIncreaseFor(NodeManager.getNodeAmount(this.guild), getCapacity());
	}
	private double storedCostIncrease() {
		return costIncrease == null ? 1.0 : costIncrease;
	}
	static double costIncreaseFor(int nodeAmount, int capacity) {
		int multiplier = Math.max(1, 1+nodeAmount-capacity);
		return 1.0+((multiplier-1.0)*0.5);
	}
	public UUID getId() {
		return id;
	}
	public void setId(UUID id) {
		this.id = id;
	}
	public Boolean hasGuild() {
		return resolveGuild() != null;
	}
	public Integer getExtraction() {
		return extraction;
	}
	public void setExtraction(Integer extraction) {
		this.extraction = extraction;
	}
	public Integer getInputCounter() {
		return inputCounter;
	}
	public void setInputCounter(Integer inputCounter) {
		this.inputCounter = inputCounter;
	}
	public Integer getCycleTime() {
		return cycleTime;
	}
	public void setCycleTime(Integer cycleTime) {
		this.cycleTime = cycleTime;
	}
	public Map<String, Double> getCompleteDrop() {
		return completeDrop;
	}
	public Double getWealthModifier() {
		return wealthModifier;
	}
	public void setWealthModifier(Double wealthModifier) {
		this.wealthModifier = wealthModifier;
	}
	public Double getPrestigeGain() {
		return prestigeGain;
	}
	public void setPrestigeGain(Double prestigeGain) {
		this.prestigeGain = prestigeGain;
	}
	public List<String> getAddedDrops() {
		return addedDrops;
	}
	public void setAddedDrops(List<String> addedDrops) {
		this.addedDrops = addedDrops;
	}
	public Double getTimeModifier() {
		return timeModifier;
	}
	public void setTimeModifier(Double timeModifier) {
		this.timeModifier = timeModifier;
	}
	public Map<String, Integer> getLastResult() {
		return lastResult;
	}
	public void setLastResult(Map<String, Integer> lastResult) {
		this.lastResult = lastResult;
	}
	/**
	 * Rolled output that could not be delivered yet, such as one held by a full hopper
	 * before overflow spilled; null when no cycle output is waiting.
	 */
	public Map<String, Integer> getPendingResult() {
		return pendingResult;
	}
	public void setPendingResult(Map<String, Integer> pendingResult) {
		this.pendingResult = pendingResult;
	}
	public NodeBlock getBlock() {
		return block;
	}
	public void setBlock(NodeBlock block) {
		this.block = block;
	}
	public NodeType getCurrentType() {
		return currentType;
	}
	public void setCurrentType(NodeType currentType) {
		this.currentType = currentType;
	}
	public Integer getYield() {
		double base = yield == null ? 0 : yield;
		double percent = yieldPercent == null ? 0.0 : yieldPercent;
		int total = Math.max(0, (int) Math.round(base * (1.0 + percent / 100.0)));
		return maxYield == null ? total : Math.min(total, Math.max(0, maxYield));
	}
	public Integer getMaxYield() {
		return maxYield;
	}
	public Integer getBaseYield() {
		return yield == null ? 0 : yield;
	}
	public Double getYieldPercent() {
		return yieldPercent == null ? 0.0 : yieldPercent;
	}
	public void setYield(Integer yield) {
		this.yield = yield;
	}
	public Integer getModifiedTime() {
		return modifiedTime;
	}
	public void setModifiedTime(Integer modifiedTime) {
		this.modifiedTime = modifiedTime;
	}
	public Integer getTimeLeft() {
		return timeLeft;
	}
	public void setTimeLeft(Integer timeLeft) {
		this.timeLeft = timeLeft;
	}
	public Guild getGuild() {
		return resolveGuild();
	}
	public void setGuild(Guild g) {
		this.guild = g;
	}
	public Boolean getIsActive() {
		return isActive;
	}
	public void setIsActive(Boolean isActive) {
		this.isActive = isActive;
	}
	public Location getLoc() {
		return loc;
	}
	public void setLoc(Location loc) {
		this.loc = loc;
	}
	public Integer getLevel() {
		return level;
	}
	public void setLevel(Integer level) {
		this.level = level;
	}
	public Integer getNaturalYield() {
		return naturalYield;
	}
	public void setNaturalYield(Integer naturalYield) {
		this.naturalYield = naturalYield;
	}
	/** Why the node does not run, as lines for its status button. */
	public List<Component> getErrors() {
		return errors;
	}
	public void setErrors(List<Component> errors) {
		this.errors = errors;
	}
	public Integer getMultiplier() {
		return multiplier;
	}
	public void setMultiplier(Integer multiplier) {
		this.multiplier = multiplier;
	}
	public double getNodeCapacityCost() {
		Formatter format = new Formatter();
		int extra = NodeManager.getExtraCapacity(resolveGuild());
		return format.formatDouble(Cache.extraCapacityCost+(Cache.extraCapacityCost*extra));
	}
	public Double getCostIncrease() {
		return costIncrease;
	}
	public void setCostIncrease(Double costIncrease) {
		this.costIncrease = costIncrease;
	}
	public boolean isClaimable() {
		return SimpleFactionsApi.ready() && resolveGuild() == null;
	}

	//Efficiency
	public double getEfficiency() {
		return efficiency;
	}

	Guild resolveGuild() {
		if (!SimpleFactionsApi.ready()) return guild;
		if(guild == null) {
			return null;
		}
		Guild live = FactionManager.getGuildByString(guild.getId());
		if(live == null) {
			guild = null;
			return null;
		}
		guild = live;
		return guild;
	}

	public boolean canHold(Guild g){
		if(g == null) return false;
		if(held(g)) return true;
		// Holding counts every member, active or not; only new claims need active ones.
		if(g.getMembers().size() >= Cache.minMembersForNode
				&& NodeManager.getNodeAmount(g)-NodeManager.getHeldNodeCapacity(g) <= 0) return true;
		// Short of members or over capacity, only an online admin leader keeps the nodes. Asked last:
		// it reads the leader's character, which a guild within its limits never needs.
		Player p = Members.player(g.getLeader());
		return p != null && p.isOnline() && Permissions.isAdmin(p);
	}

	/**
	 * A realm SimpleFactions holds after its last member died keeps its nodes, paused like its other
	 * upkeep, so they wait for its revived leader or will heir instead of going to whoever claims them
	 * first. A closed realm's guild is gone, which frees them. SimpleFactions before 4.7.0 has no held realms.
	 */
	public static boolean held(Guild g) {
		try {
			return g != null && g.isHeld();
		} catch (LinkageError olderSimpleFactions) {
			return false;
		}
	}

	public boolean canClaim(Player p, Guild g){
		if(Permissions.isAdmin(p)) return true;
		if(!isClaimable()) return false;
		if(net.tfminecraft.dowsing.utils.ActiveMembers.count(g) < Cache.minMembersForNode){
			Texts.send(p, "node.members-needed-to-claim", Arg.text("count", Cache.minMembersForNode));
			return false;
		}
		if(NodeManager.getNodeAmount(g)-NodeManager.getNodeCapacity(g) >= 0 && !block.isSpecial()) {
			Texts.send(p, "node.capacity-full");
			return false;
		}
		return true;
	}

	public Node(Location l, Guild g, NodeBlock b) {
		this.id = UUID.randomUUID();
		this.block = b;
		this.loc = l;
		this.guild = g;
		if(b.isSpecial()){
			this.guild = null;
		}
		this.efficiency = 50;
		this.isActive = false;
		this.level = 1;
		this.yield = 0;
		this.yieldPercent = 0.0;
		this.timeModifier = 0.0;
		this.prestigeGain = 0.0;
		this.wealthModifier = 0.0;
		this.cycleTime = 0;
		this.currentType = b.getTypes().get(0);
		this.upkeep = 0.0;
		this.naturalYield = 0;
		try {
			this.naturalYield = getNaturalYieldFromChunk(this.currentType.getResource(), this.loc);
		} catch (IOException e) {
			e.printStackTrace();
		}
		this.timeLeft = currentType.getTimer();
		this.modifiedTime = timeLeft;
		this.inputCounter = 0;
		this.multiplier = 1;
		this.costIncrease = 1.0;
		if(!isClaimable()) update();
		
	}
	public Node(UUID id, NodeBlock b, Location l, Guild g, Boolean active, int lvl, int cycleTime, NodeType currentType, int timeLeft, int inputCounter, double efficiency) {
		this.id = id;
		this.block = b;
		this.loc = l;
		this.guild = g;
		this.efficiency = efficiency;
		this.isActive = active;
		this.level = lvl;
		this.yield = 0;
		this.yieldPercent = 0.0;
		this.timeModifier = 0.0;
		this.addedDrops = new ArrayList<String>();
		this.extraction = 0;
		this.naturalYield = 0;
		this.upkeep = 0.0;
		this.prestigeGain = 0.0;
		this.wealthModifier = 0.0;
		this.cycleTime = cycleTime;
		this.timeLeft = timeLeft;
		this.modifiedTime = timeLeft;
		this.inputCounter = inputCounter;
		this.multiplier = 1;
		this.costIncrease = 1.0;
		this.currentType = currentType;
		if(!isClaimable()) update();
	}
	Integer getNaturalYieldFromChunk(NodeBlock b, Location l) throws NumberFormatException, IOException {
		Database db = new Database();
		if(db.hasResource(l.getChunk())) {
			String resource = db.getResource(l.getChunk()).split("\\.")[0];
			Integer yield = Integer.parseInt(db.getResource(l.getChunk()).split("\\.")[1]);
			if(b.getResource().equalsIgnoreCase(resource)) {
				return yield;
			}
		}
		return 0;
	}

	public void check() {
		if (!SimpleFactionsApi.ready()) return;
		check(resolveGuild());
	}

	/**
	 * {@link #check()} for a caller that has just resolved this node's guild, so the particle pass
	 * looks each node's guild up once instead of three times. Null is an unclaimed node.
	 */
	public void check(Guild g) {
		if(g == null) return;
		if(NodeManager.canHold(this, g)) return;
		Player p = Members.player(g.getLeader());
		if(p != null && p.isOnline()) {
			Texts.send(p, "node.lost", Texts.name("resource", block.getResource()));
			p.closeInventory();
		}
		guild = null;
		NodeManager.released(g, this);
		NodeManager.requestNodeBenefitSync();
	}

	/** Sends a message to the owning guild's online members. */
	public void notifyGuild(String key, Arg... args) {
		Guild g = resolveGuild();
		if(g == null) return;
		for(String member : g.getMembers()) {
			Player p = Members.player(member);
			if(p != null) Texts.send(p, key, args);
		}
	}

	private void addError(String key, Arg... args) {
		this.errors.addAll(Texts.lore(key, args));
	}

	public void tick() {
		if(!isClaimable()) this.timeLeft = this.timeLeft-1;
	}
	public void tickCycle() {
		if(!isClaimable()) this.cycleTime = this.cycleTime+1;
	}
	public void input() {
		NodeEngine ng = new NodeEngine();
		Boolean failed = false;
		this.errors.clear();
		if(!ng.hasBarrel(this)) {
			failed = true;
			addError("status.no-barrel");
		}
		if(!ng.hasHopper(this)) {
			failed = true;
			addError("status.no-hopper");
			addError("status.no-resources");
		}
		if(ng.hasBarrel(this)) {
			if(!ng.hasInputs(this)) {
				failed = true;
				addError("status.no-resources");
			}
		}
		if(failed) {
			if(this.isActive) {
				this.deActivate();
			}
			this.update();
			return;
		}
		ng.takeInputs(this);
	}
	public void refund() {
		if(this.broken) return;
		NodeEngine ng = new NodeEngine();
		Boolean failed = false;
		this.errors.clear();
		if(!ng.hasBarrel(this)) {
			failed = true;
			addError("status.no-barrel");
		}
		if(!ng.hasHopper(this)) {
			failed = true;
			addError("status.no-hopper");
			addError("status.no-resources");
		}
		if(failed) {
			if(this.isActive) {
				this.deActivate();
			}
			this.update();
			return;
		}
		ng.refund(this);;
	}
	public void activate() {
		if(this.broken) return;
		if(hasPendingRefund()) {
			deActivate();
			return;
		}
		if(isClaimable()) return;
		NodeEngine ng = new NodeEngine();
		Boolean failed = false;
		this.errors.clear();
		if(!ng.hasBarrel(this)) {
			failed = true;
			addError("status.no-barrel");
		}
		if(!ng.hasHopper(this)) {
			failed = true;
			addError("status.no-hopper");
			addError("status.no-resources");
		}
		if(ng.hasBarrel(this)) {
			if(!ng.hasInputs(this)) {
				failed = true;
				addError("status.no-resources");
			}
		}
		if(this.guild == null || this.guild.getBank() == null || this.guild.isBankrupt()) {
			failed = true;
			addError("status.no-bank");
		}
		if(this.guild != null && this.guild.getBank() != null) {
			if(this.guild.isBankrupt() || this.guild.getBank().getWealth() < getDailyUpkeep()) {
				failed = true;
				addError("status.no-upkeep");
			}
		}
		if(this.currentType.getBiomes().size() > 0) {
			String biome = this.loc.getBlock().getBiome().toString();
			if(!this.currentType.getBiomes().contains(biome)) {
				failed = true;
				addError("status.wrong-biome");
			}
		}
		for(NodeSlot slot : this.currentType.getSlots()) {
			if(!ng.checkPrerequisite(slot.getActivePm(), this)) {
				failed = true;
				addError("status.method-needed",
						Arg.text("method", WordUtils.capitalize(slot.getActivePm().getId().replace("_", " "))),
						Arg.text("needed", WordUtils.capitalize(slot.getActivePm().getPrerequisite().replace("_", " "))));
			}
		}
		if(failed) {
			return;
		}
		if(this.pendingResult != null && !this.pendingResult.isEmpty()) {
			// Settle held output before new inputs are taken, so a later refund cannot cancel it.
			if(!new ItemDropper().dropItems(this)) {
				addError("status.output-held");
				return;
			}
		}
		this.isActive = true;
		this.timeLeft = this.modifiedTime;
		this.cycleTime = 0;
		ng.takeInputs(this);
		NodeManager.requestNodeBenefitSync();
	}
	/** Whether an inactive node still owes refunds from an interrupted cycle. */
	public boolean hasPendingRefund() {
		return !this.isActive && this.inputCounter > 0
				&& this.cycleTime >= 0 && this.cycleTime < Cache.cycleLength;
	}
	public void deActivate() {
		this.isActive = false;
		// A broken node is terminal: stale menus must not refund or restart it.
		if(this.broken) return;
		if(isClaimable()) return;
		if(this.cycleTime >= 0 && this.cycleTime < Cache.cycleLength) {
			boolean refunded = this.getInputCounter() > 0;
			while(this.getInputCounter() > 0) {
				int pendingInputs = this.getInputCounter();
				refund();
				// A missing barrel or hopper prevents refunds. Keep the pending inputs for retry.
				if(this.getInputCounter() >= pendingInputs) break;
			}
			// Returning this cycle's inputs cancels its held output; incomplete refunds keep it.
			if(refunded && this.getInputCounter() == 0) setPendingResult(null);
		}
		NodeManager.requestNodeBenefitSync();
	}

	public void growEfficiency() {
		// A held realm has no members, which would cap its nodes' efficiency at 0 until it is taken on.
		if(resolveGuild() == null || held(guild)) return;
		int members = net.tfminecraft.dowsing.utils.ActiveMembers.count(guild);
		double growth = Math.min(1.0, members*Cache.efficiencyGrowthPerMember);
		updateEfficiency(growth);
	}

	public double getMaxEfficiency() {
		if(resolveGuild() == null) return 0;
		return Math.min(100.0, net.tfminecraft.dowsing.utils.ActiveMembers.count(guild)*Cache.maxEfficiencyPerMember);
	}

	public void updateEfficiency(double eff) {
		efficiency += eff;
		if(efficiency < 0) efficiency = 0;
		if(efficiency > getMaxEfficiency()) efficiency = getMaxEfficiency();
	}

	public void updateEfficiencyTime() {
		int old = modifiedTime;

		// Scale goes from 4x (eff=0) down to 1x (eff=100)
		double scale = 4.0 - (efficiency / 100.0) * 3.0;

		modifiedTime = (int) Math.round(modifiedTime * scale);
	}


	public void update() {
		if(isClaimable()) return;
		this.yield = 0;
		this.yieldPercent = 0.0;
		this.maxYield = null;
		this.timeModifier = 0.0;
		this.addedDrops = new ArrayList<String>();
		this.extraction = 0;
		this.naturalYield = 0;
		this.upkeep = 0.0;
		this.prestigeGain = 0.0;
		try {
			this.naturalYield = getNaturalYieldFromChunk(this.currentType.getResource(), this.loc);
		} catch (IOException e) {
			e.printStackTrace();
		}
		for(NodeSlot slot : this.getCurrentType().getSlots()) {
			ProductionMethod pm = slot.getActivePm();
			for(String s : pm.getEffects()) {
				if(s.contains("extraction") && this.getNaturalYield() < 1) {
					continue;
				}
				runEffect(s);
			}
		}
		Level lvl = this.getCurrentType().getLevels().get(this.getLevel()-1);
		for(String s : lvl.getEffects()) {
			runEffect(s);
		}
		Double newWealthModifier = 0.0;
		for(Level l : this.getCurrentType().getLevels()) {
			if(l.getLevel() <= this.getLevel()) {
				newWealthModifier = newWealthModifier+l.getCost();
			}
		}
		this.wealthModifier = newWealthModifier;
		if(this.extraction > this.naturalYield) {
			this.extraction = this.naturalYield;
		}
		if(this.naturalYield > 0) {
			Integer extractionY = this.currentType.getYieldNaturalYield();
			Double timeY = this.currentType.getTimeNaturalYield();
			Integer e = this.extraction;
			if(e > 0) {
				timeModifier = timeModifier+(timeY*e);
			}
			while(e >= extractionY) {
				this.yield++;
				e = e-extractionY;
			}
		}
		if(this.timeModifier < -99) {
			modifiedTime = 1;
		} else {
			modifiedTime = (int) Math.round(this.getCurrentType().getTimer()*(1+(this.timeModifier/100)));
		}
		updateEfficiencyTime();
		if(timeLeft > modifiedTime) timeLeft = modifiedTime;
		setCompleteDrops();
		int nodeAmount = NodeManager.getNodeAmount(this.guild);
		int capacity = getCapacity();
		this.multiplier = Math.max(1, 1+nodeAmount-capacity);
		Formatter format = new Formatter();
		this.costIncrease = format.formatDouble(costIncreaseFor(nodeAmount, capacity));
		this.upkeep = format.formatDouble(this.upkeep);
	}
	Double getAddedPrestige(String e) {
		String type = e.split("\\(")[0];
		if(type.equalsIgnoreCase("prestige")) {
			return Double.parseDouble(e.split("\\(")[1].replace(")", ""));
		}
		return 0.0;
	}
	public int getCapacity() {
		return NodeManager.getNodeCapacity(resolveGuild());
	}
	void setCompleteDrops() {
		this.completeDrop.clear();
		for(String s : this.getCurrentType().getDrops()) {
			addCompleteDrop(s);
		}
		for(String s : this.addedDrops) {
			addCompleteDrop(s);
		}
	}
	void addCompleteDrop(String token) {
		String[] drop = DropPaths.parseStored(token);
		if(drop == null) {
			return;
		}
		String key = drop[0];
		Double amount = Double.parseDouble(drop[1]);
		if(this.completeDrop.containsKey(key)) {
			amount = amount+this.completeDrop.get(key);
		}
		this.completeDrop.put(key, amount);
	}
	void runEffect(String e) {
		String type = e.split("\\(")[0];
		if(type.equalsIgnoreCase("time_modifier")) {
			timeModifier = timeModifier+Double.parseDouble(e.split("\\(")[1].replace(")", ""));
		} else if(type.equalsIgnoreCase("yield")) {
			yield = yield+Integer.parseInt(e.split("\\(")[1].replace(")", ""));
		} else if(type.equalsIgnoreCase("yield_percent")) {
			yieldPercent = yieldPercent+Double.parseDouble(e.split("\\(")[1].replace(")", ""));
		} else if(type.equalsIgnoreCase("max_yield")) {
			int cap = Integer.parseInt(e.split("\\(")[1].replace(")", ""));
			maxYield = maxYield == null ? cap : Math.min(maxYield, cap);
		} else if(type.equalsIgnoreCase("add_drop")) {
			String[] drop = DropPaths.parseAddDropEffect(e);
			if(drop != null) {
				addedDrops.add(DropPaths.formatStored(drop[0], Double.parseDouble(drop[1])));
			}
		} else if(type.equalsIgnoreCase("extraction")) {
			extraction = extraction+Integer.parseInt(e.split("\\(")[1].replace(")", ""));
		} else if(type.equalsIgnoreCase("upkeep")) {
			upkeep = upkeep+Double.parseDouble(e.split("\\(")[1].replace(")", ""));
		} else if(type.equalsIgnoreCase("prestige")) {
			prestigeGain = prestigeGain+getAddedPrestige(e);
		}
	}
	public Integer getNaturalYieldFromChunk(String resource, Location l) throws IOException {
		if(!Cache.naturalYieldEnabled) {
			return 0;
		}
		Chunk c = l.getChunk();
		Database db = new Database();
		if(db.hasResource(c)) {
			String s = db.getResource(c);
			String dbResource = s.split("\\.")[0];
			Integer yield = Integer.parseInt(s.split("\\.")[1]);
			if(resource.equalsIgnoreCase(dbResource)) {
				return yield;
			}
		}
		return 0;
	}
	public void breakNode() {
		// Stale menus can repeat removal; the node item and held output must drop only once.
		if(this.broken) return;
		this.broken = true;
		String path = this.getBlock().getBlock();
		String type = path.split("\\.")[0];
		if(type.equalsIgnoreCase("v")) {
			this.loc.getBlock().setType(Material.AIR);
		} else if(type.equalsIgnoreCase("ia")) {
			removeNearbyFurniture();
			if(this.loc.getBlock().getType() != Material.AIR) {
				this.loc.getBlock().setType(Material.AIR);
			}
		}
		Location loc = new Location(this.getLoc().getWorld(), this.getLoc().getX(), this.getLoc().getY(), this.getLoc().getZ());
		loc.add(0.5,0,0.5);
		ItemDropper dropper = new ItemDropper();
		Map<String, Integer> heldOutput = this.pendingResult;
		setPendingResult(null);
		if(heldOutput != null) {
			// Removing the node returns its held output instead of discarding it.
			for(Map.Entry<String, Integer> entry : heldOutput.entrySet()) {
				for(int count = 0; count < entry.getValue(); count++) {
					dropper.dropItem(loc, entry.getKey(), false);
				}
			}
		}
		dropper.dropItem(loc, path, false);
		loc.getWorld().playSound(loc, Sound.ENTITY_GLOW_ITEM_FRAME_REMOVE_ITEM, 0.5f, 1f);
		NodeManager.requestNodeBenefitSync();
		// Last, so a failure here cannot cost the node item or its held output.
		try {
			NodeManager.releaseChunkOf(this);
		} catch(RuntimeException ex) {
			DowsingMain.plugin.getLogger().log(java.util.logging.Level.SEVERE, "Failed to let go of node " + id + "'s chunk", ex);
		}
	}

	private void removeNearbyFurniture() {
		Location center = this.loc.clone().add(0.5, 0.5, 0.5);
		for(Entity entity : this.loc.getWorld().getNearbyEntities(center, 1.5, 1.5, 1.5)) {
			if(!isFurnitureCarrier(entity)) continue;
			CustomFurniture furniture = lookupFurniture(entity);
			if(furniture != null) {
				furniture.remove(false);
				break;
			}
		}
	}

	private static CustomFurniture lookupFurniture(Entity entity) {
		try {
			return CustomFurniture.byAlreadySpawned(entity);
		} catch (RuntimeException ex) {
			// ItemsAdder throws for entities that are not furniture instead of returning null.
			return null;
		}
	}

	private static boolean isFurnitureCarrier(Entity entity) {
		return entity instanceof ArmorStand || entity instanceof ItemFrame || entity instanceof ItemDisplay;
	}
}
