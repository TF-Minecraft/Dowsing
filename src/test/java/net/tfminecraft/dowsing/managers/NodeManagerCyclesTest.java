package net.tfminecraft.dowsing.managers;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Entity;
import org.bukkit.inventory.InventoryView;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import dev.lone.itemsadder.api.CustomFurniture;
import net.tfminecraft.dowsing.Cache;
import net.tfminecraft.dowsing.DowsingMain;
import net.tfminecraft.dowsing.loaders.BlockLoader;
import net.tfminecraft.dowsing.loaders.PMLoader;
import net.tfminecraft.dowsing.loaders.TypeLoader;
import net.tfminecraft.dowsing.objects.Node;
import net.tfminecraft.dowsing.objects.NodeBlock;
import net.tfminecraft.dowsing.objects.NodeType;
import net.tfminecraft.dowsing.utils.ItemDropper;
import net.tfminecraft.dowsing.utils.NodeEngine;
import net.tfminecraft.simplefactions.api.SimpleFactionsApi;
import net.tfminecraft.simplefactions.guild.Guild;
import net.tfminecraft.simplefactions.managers.FactionManager;
import net.tfminecraft.simplefactions.objects.Faction;
import net.tfminecraft.simplefactions.objects.Modifier;

class NodeManagerCyclesTest {
    NodeManagerEventsTest.Fixture f;
    @BeforeEach void setUp() throws Exception { f = new NodeManagerEventsTest.Fixture(); }
    @AfterEach void tearDown() throws Exception { f.close(); }

    @Test
    void factionBenefitsAggregateOnlyActiveOwnedNodesAndClearStaleBenefits() {
        Faction faction = mock(Faction.class), empty = mock(Faction.class);
        Guild main = mock(Guild.class), emptyMain = mock(Guild.class);
        when(faction.getOrCreateMainGuild()).thenReturn(main); when(empty.getOrCreateMainGuild()).thenReturn(emptyMain);
        when(f.guild.getFaction()).thenReturn(faction);
        f.factions.when(FactionManager::getCopy).thenReturn(new ArrayList<>(List.of(faction, empty)));
        Node active = f.node, another = f.nodeAt(f.location), inactive = f.nodeAt(f.location), unowned = f.nodeAt(f.location);
        when(active.getIsActive()).thenReturn(true); when(active.getPrestigeGain()).thenReturn(2.0); when(active.getWealthModifier()).thenReturn(10.0);
        when(another.getIsActive()).thenReturn(true); when(another.getPrestigeGain()).thenReturn(3.5); when(another.getWealthModifier()).thenReturn(20.0);
        when(unowned.hasGuild()).thenReturn(false);
        Node stale = f.nodeAt(f.location); when(stale.getIsActive()).thenReturn(true); when(stale.getGuild()).thenReturn(null);
        Guild withoutFaction = mock(Guild.class); Node independent = f.nodeAt(f.location);
        when(independent.getGuild()).thenReturn(withoutFaction); when(independent.getIsActive()).thenReturn(true);
        NodeManager.nodes.addAll(List.of(active, another, inactive, unowned, stale, independent));
        NodeManager.requestNodeBenefitSync();
        verify(faction).setPersistentPrestigeModifier("Nodes", 5.5); verify(faction).updatePrestige();
        verify(empty).setPersistentPrestigeModifier("Nodes", 0.0); verify(empty).updatePrestige();
        ArgumentCaptor<Modifier> modifier = ArgumentCaptor.forClass(Modifier.class);
        verify(main).addWealthModifier(modifier.capture()); assertEquals("Nodes", modifier.getValue().getType());
        assertEquals(30.0, modifier.getValue().getAmount()); assertTrue(modifier.getValue().isPersistent()); verify(main).updateWealth();
        verify(emptyMain).addWealthModifier(modifier.capture()); assertEquals(0.0, modifier.getValue().getAmount()); verify(emptyMain).updateWealth();
    }

    @Test
    void syncDropsANodeValueLeftOnAGuildThatIsNoLongerItsRealmsOwn() {
        Guild formerRealm = mock(Guild.class), ordinary = mock(Guild.class), realm = mock(Guild.class);
        List<Modifier> stale = new ArrayList<>(List.of(new Modifier("Bank", 5.0, false), new Modifier("Nodes", 40.0, true)));
        when(formerRealm.getWealthModifiers()).thenReturn(stale);
        when(ordinary.getWealthModifiers()).thenReturn(new ArrayList<>(List.of(new Modifier("Bank", 1.0, false))));
        Faction owner = mock(Faction.class); when(owner.getOrCreateMainGuild()).thenReturn(realm);
        f.factions.when(FactionManager::getCopy).thenReturn(new ArrayList<>(List.of(owner)));
        // Only the guild a realm names as its own keeps a value, whatever its type says.
        when(formerRealm.isBase()).thenReturn(true);
        f.factions.when(FactionManager::getAllGuilds).thenReturn(new ArrayList<>(java.util.Arrays.asList(formerRealm, ordinary, realm, null)));
        NodeManager.syncFactionNodeBenefits();
        assertEquals(List.of("Bank"), stale.stream().map(Modifier::getType).toList());
        verify(formerRealm).updateWealth();
        verify(ordinary, never()).updateWealth();
        verify(realm, never()).getWealthModifiers(); verify(realm).updateWealth();
    }

    @Test
    void theMinuteCheckResyncsOnlyWhenANodesGuildOrRealmChanged() {
        Faction first = mock(Faction.class), second = mock(Faction.class);
        Guild firstMain = mock(Guild.class), secondMain = mock(Guild.class);
        when(first.getOrCreateMainGuild()).thenReturn(firstMain); when(second.getOrCreateMainGuild()).thenReturn(secondMain);
        f.factions.when(FactionManager::getCopy).thenReturn(new ArrayList<>(List.of(first, second)));
        when(f.guild.getFaction()).thenReturn(first);
        when(f.node.getIsActive()).thenReturn(true); when(f.node.getWealthModifier()).thenReturn(10.0);
        Node idle = f.nodeAt(f.location);
        NodeManager.nodes.addAll(List.of(f.node, idle));
        NodeManager.syncFactionNodeBenefits();
        verify(first, times(1)).updatePrestige();
        NodeManager.syncIfRealmsChanged();
        verify(first, times(1)).updatePrestige();
        // The guild's realm dissolved into another one: the node's value has to follow it.
        when(f.guild.getFaction()).thenReturn(second);
        NodeManager.syncIfRealmsChanged();
        verify(first, times(2)).updatePrestige();
        ArgumentCaptor<Modifier> modifier = ArgumentCaptor.forClass(Modifier.class);
        verify(secondMain, times(2)).addWealthModifier(modifier.capture());
        assertEquals(10.0, modifier.getValue().getAmount());
        NodeManager.syncIfRealmsChanged();
        verify(first, times(2)).updatePrestige();
        Guild other = mock(Guild.class); when(other.getFaction()).thenReturn(second);
        when(f.node.getGuild()).thenReturn(other);
        NodeManager.syncIfRealmsChanged();
        verify(first, times(3)).updatePrestige();
        when(f.node.getGuild()).thenReturn(null);
        NodeManager.syncIfRealmsChanged();
        verify(first, times(4)).updatePrestige();
        NodeManager.nodes.remove(idle);
        NodeManager.syncIfRealmsChanged();
        verify(first, times(4)).updatePrestige();
        NodeManager.nodes.clear();
        NodeManager.syncIfRealmsChanged();
        verify(first, times(5)).updatePrestige();
        net.tfminecraft.dowsing.testsupport.FactionFixture.api.when(net.tfminecraft.simplefactions.api.SimpleFactionsApi::ready).thenReturn(false);
        NodeManager.nodes.add(f.node);
        NodeManager.syncIfRealmsChanged();
        verify(first, times(5)).updatePrestige();
    }

    @Test
    void countsCapacityAndUpkeepRespectOwnershipSpecialNodesAndPurchasedLimits() {
        assertEquals(0, NodeManager.getExtraCapacity(null)); assertFalse(NodeManager.canPurchaseCapacity(null));
        assertEquals(0, NodeManager.getTotalUpkeep(null)); assertEquals(0, NodeManager.getNodeAmount(null));
        assertEquals(1, NodeManager.getNodeCapacity(null)); assertEquals(1, NodeManager.getNodeCapacity(f.guild));
        NodeManager.nodes.add(f.node); when(f.node.getIsActive()).thenReturn(true); when(f.node.getDailyUpkeep(any(java.util.function.IntSupplier.class))).thenReturn(2.25);
        Node inactive = f.nodeAt(f.location), unowned = f.nodeAt(f.location), other = f.nodeAt(f.location);
        when(unowned.getGuild()).thenReturn(null); when(unowned.getIsActive()).thenReturn(true);
        Guild otherGuild = mock(Guild.class); when(otherGuild.getId()).thenReturn("other"); when(other.getGuild()).thenReturn(otherGuild); when(other.getIsActive()).thenReturn(true);
        NodeManager.nodes.addAll(List.of(inactive, unowned, other));
        assertEquals(2, NodeManager.getNodeAmount(f.guild)); assertEquals(2.25, NodeManager.getTotalUpkeep(f.guild));
        when(f.block.isSpecial()).thenReturn(true); assertEquals(0, NodeManager.getNodeAmount(f.guild));
        Cache.extraCapacity = true; Cache.membersPerCapacity = 1; Cache.maxMemberCapacity = 1;
        NodeManager.extraCapacityByGuild.put("guild", 2); assertEquals(4, NodeManager.getNodeCapacity(f.guild));
        assertTrue(NodeManager.canPurchaseCapacity(f.guild)); NodeManager.extraCapacityByGuild.put("guild", 3);
        assertFalse(NodeManager.canPurchaseCapacity(f.guild));
        when(f.guild.isHeld()).thenReturn(true);
        assertEquals(0, NodeManager.getTotalUpkeep(f.guild));
    }

    @Test
    void aHeldRealmsNodesPauseInsteadOfProducing() {
        Node held = f.nodeAt(f.location);
        when(held.getIsActive()).thenReturn(true); when(held.getGuild()).thenReturn(f.guild);
        when(f.guild.isHeld()).thenReturn(true);
        NodeManager.nodes.add(held);
        try (Cycles cycles = new Cycles(); var droppers = mockConstruction(ItemDropper.class)) {
            f.manager.start(); cycles.tasks.get(1200L).run();
            verify(held, never()).tickCycle(); verify(held, never()).tick(); assertTrue(droppers.constructed().isEmpty());
            verify(f.world, never()).setChunkForceLoaded(0, 0, true);
        }
    }

    @Test
    void anIdleNodesChunkIsLetGoAndForcedAgainOnceItProduces() {
        Node node = f.node; NodeManager.nodes.add(node);
        // Switched off before a restart: the saved force flag is let go on the first pass.
        when(f.world.isChunkForceLoaded(0, 0)).thenReturn(true);
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, false);
        when(f.world.isChunkForceLoaded(0, 0)).thenReturn(false); when(node.getIsActive()).thenReturn(true);
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, true);
        when(f.world.isChunkForceLoaded(0, 0)).thenReturn(true);
        NodeManager.holdNodeChunks();
        verify(f.world, times(1)).setChunkForceLoaded(0, 0, true);
        when(node.getIsActive()).thenReturn(false);
        NodeManager.holdNodeChunks();
        verify(f.world, times(2)).setChunkForceLoaded(0, 0, false);
    }

    @Test
    void afterTheFirstPassOnlyChunksThisStartForcedAreLetGo() {
        Node idle = f.nodeAt(new Location(f.world, 40, 64, -20)); NodeManager.nodes.add(idle);
        NodeManager.holdNodeChunks();
        // Forced later by someone else, such as staff: Dowsing leaves it alone.
        when(f.world.isChunkForceLoaded(2, -2)).thenReturn(true);
        NodeManager.holdNodeChunks();
        verify(f.world, never()).setChunkForceLoaded(2, -2, false);
    }

    @Test
    void aBrokenNodesChunkIsLetGoAtOnceUnlessAnotherProducingNodeIsInIt() {
        Node producing = f.nodeAt(f.location), removed = f.nodeAt(f.location);
        when(producing.getIsActive()).thenReturn(true); when(removed.getIsActive()).thenReturn(true);
        Node alone = f.nodeAt(new Location(f.world, 40, 64, -20)); when(alone.getIsActive()).thenReturn(true);
        NodeManager.nodes.addAll(List.of(producing, removed, alone));
        when(f.world.isChunkForceLoaded(anyInt(), anyInt())).thenReturn(true);
        NodeManager.releaseChunkOf(removed);
        verify(f.world, never()).setChunkForceLoaded(0, 0, false);
        NodeManager.releaseChunkOf(alone);
        verify(f.world).setChunkForceLoaded(2, -2, false);
        NodeManager.releaseChunkOf(f.nodeAt(new Location(null, 1, 2, 3)));
    }

    @Test
    void heldRealmAndUnownedNodesLetTheirChunksGo() {
        World other = mock(World.class);
        Node held = f.nodeAt(f.location), unowned = f.nodeAt(new Location(other, 20, 64, 20));
        when(held.getIsActive()).thenReturn(true); when(f.guild.isHeld()).thenReturn(true);
        when(unowned.getIsActive()).thenReturn(true); when(unowned.hasGuild()).thenReturn(false);
        when(f.world.isChunkForceLoaded(0, 0)).thenReturn(true); when(other.isChunkForceLoaded(1, 1)).thenReturn(true);
        NodeManager.nodes.addAll(List.of(held, unowned));
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, false); verify(other).setChunkForceLoaded(1, 1, false);
        verify(f.world, never()).setChunkForceLoaded(0, 0, true);
    }

    @Test
    void chunkLoadingWaitsForSimpleFactionsAndSkipsNodesWithoutAWorld() {
        Node noWorld = f.nodeAt(new Location(null, 1, 2, 3)), noLocation = f.nodeAt(f.location);
        when(noWorld.getIsActive()).thenReturn(true); when(noLocation.getLoc()).thenReturn(null);
        NodeManager.nodes.addAll(List.of(f.node, noWorld, noLocation));
        when(f.node.getIsActive()).thenReturn(true);
        net.tfminecraft.dowsing.testsupport.FactionFixture.api.when(SimpleFactionsApi::ready).thenReturn(false);
        NodeManager.holdNodeChunks();
        verify(f.world, never()).isChunkForceLoaded(anyInt(), anyInt());
        net.tfminecraft.dowsing.testsupport.FactionFixture.api.when(SimpleFactionsApi::ready).thenReturn(true);
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, true);
    }

    @Test
    void aChunkLoadingFailureIsLoggedAndNodesStillProduce() {
        Cache.timedNodeChunks = false;
        Node node = f.node; when(node.getIsActive()).thenReturn(true); when(node.getTimeLeft()).thenReturn(10); when(node.getCycleTime()).thenReturn(1);
        NodeManager.nodes.add(node);
        when(f.world.isChunkForceLoaded(0, 0)).thenThrow(new IllegalStateException("world gone"));
        try (Cycles cycles = new Cycles()) {
            f.manager.start(); cycles.tasks.get(1200L).run();
            verify(f.logger).log(eq(java.util.logging.Level.SEVERE), contains("Failed to hold node chunk 0, 0"), any(IllegalStateException.class));
            verify(node).tick();
        }
    }

    @Test
    void aNodeThatCannotBeCheckedKeepsItsChunkAndTheOthersGoOn() {
        Node broken = f.nodeAt(f.location), other = f.nodeAt(new Location(f.world, 40, 64, -20));
        when(broken.getIsActive()).thenReturn(true); NodeManager.nodes.add(broken);
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, true);
        when(f.world.isChunkForceLoaded(0, 0)).thenReturn(true);
        when(broken.hasGuild()).thenThrow(new IllegalStateException("guild lookup failed"));
        when(other.getIsActive()).thenReturn(true); NodeManager.nodes.add(other);
        try (Cycles cycles = new Cycles()) {
            f.manager.start(); cycles.tasks.get(1200L).run();
            verify(f.logger).log(eq(java.util.logging.Level.SEVERE), contains("for chunk loading"), any(IllegalStateException.class));
            verify(f.world).setChunkForceLoaded(2, -2, true);
            verify(f.world, never()).setChunkForceLoaded(0, 0, false);
        }
        // A node whose location cannot be read is skipped and logged.
        Node lost = f.nodeAt(f.location); when(lost.getLoc()).thenThrow(new IllegalStateException("no location")); NodeManager.nodes.add(lost);
        NodeManager.holdNodeChunks(); NodeManager.nodes.remove(lost);
        verify(f.logger).log(eq(java.util.logging.Level.SEVERE), contains("Failed to find node"), any(IllegalStateException.class));
        // Still tracked: once it can be checked again and is idle, it is let go.
        doReturn(true).when(broken).hasGuild(); when(broken.getIsActive()).thenReturn(false);
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, false);
    }

    @Test
    void aFirstPassFailureStillLetsALaterPassClearAnOldFlag() {
        Node node = f.node; when(node.getIsActive()).thenReturn(true); NodeManager.nodes.add(node);
        when(f.world.isChunkForceLoaded(0, 0)).thenReturn(true);
        when(node.hasGuild()).thenThrow(new IllegalStateException("guild lookup failed"));
        NodeManager.holdNodeChunks();
        verify(f.world, never()).setChunkForceLoaded(0, 0, false);
        doReturn(true).when(node).hasGuild(); when(node.getIsActive()).thenReturn(false);
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, false);
    }

    @Test
    void noHeldChunkIsLetGoInAPassWhereANodesLocationCannotBeRead() {
        Node node = f.node; when(node.getIsActive()).thenReturn(true); NodeManager.nodes.add(node);
        NodeManager.holdNodeChunks();
        when(f.world.isChunkForceLoaded(0, 0)).thenReturn(true);
        when(node.getLoc()).thenThrow(new IllegalStateException("no location"));
        NodeManager.holdNodeChunks();
        verify(f.world, never()).setChunkForceLoaded(0, 0, false);
        // Still tracked: once the location reads again and the node is idle, it is let go.
        doReturn(f.location).when(node).getLoc(); when(node.getIsActive()).thenReturn(false);
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, false);
    }

    @Test
    void aFirstPassWithAnUnreadableLocationLetsNothingGoAndCleansUpLater() {
        Node producing = f.nodeAt(f.location), idle = f.nodeAt(f.location);
        when(producing.getIsActive()).thenReturn(true);
        when(producing.getLoc()).thenThrow(new IllegalStateException("no location"));
        NodeManager.nodes.addAll(List.of(producing, idle));
        when(f.world.isChunkForceLoaded(0, 0)).thenReturn(true);
        // The idle node shares the chunk of the node whose location cannot be read: not let go.
        NodeManager.holdNodeChunks();
        verify(f.world, never()).setChunkForceLoaded(0, 0, false);
        // The first-pass clean-up still runs once every location reads.
        doReturn(f.location).when(producing).getLoc(); when(producing.getIsActive()).thenReturn(false);
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, false);
    }

    @Test
    void aNodeThatFailsValidationDoesNotStopTheOthers() {
        Node lost = f.nodeAt(f.location), invalid = f.nodeAt(f.location);
        when(lost.getLoc()).thenThrow(new IllegalStateException("no location"));
        NodeManager.nodes.addAll(List.of(lost, invalid));
        when(f.worldBlock.getType()).thenReturn(Material.AIR);
        f.manager.validate();
        verify(invalid).breakNode(); assertFalse(NodeManager.nodes.contains(invalid)); assertTrue(NodeManager.nodes.contains(lost));
        verify(f.logger).log(eq(java.util.logging.Level.SEVERE), contains("Failed to validate node"), any(IllegalStateException.class));
    }

    @Test
    void aHeldChunkWhoseCheckFailsStaysTrackedAndIsLetGoLater() {
        Node node = f.node; when(node.getIsActive()).thenReturn(true); NodeManager.nodes.add(node);
        NodeManager.holdNodeChunks();
        when(f.world.isChunkForceLoaded(0, 0)).thenThrow(new IllegalStateException("bad chunk"));
        NodeManager.holdNodeChunks();
        doReturn(true).when(f.world).isChunkForceLoaded(0, 0); when(node.getIsActive()).thenReturn(false);
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, false);
    }

    @Test
    void aFailedReleaseOfABrokenNodesChunkIsRetriedByTheNextPass() {
        Node node = f.node; when(node.getIsActive()).thenReturn(true); NodeManager.nodes.add(node);
        NodeManager.holdNodeChunks();
        when(f.world.isChunkForceLoaded(0, 0)).thenThrow(new IllegalStateException("bad chunk"));
        NodeManager.releaseChunkOf(node); NodeManager.nodes.remove(node);
        doReturn(true).when(f.world).isChunkForceLoaded(0, 0);
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, false);
    }

    @Test
    void aChunkThatFailsIsRetriedAndDoesNotStopTheOthers() {
        Node first = f.nodeAt(f.location), second = f.nodeAt(new Location(f.world, 40, 64, -20));
        when(first.getIsActive()).thenReturn(true); when(second.getIsActive()).thenReturn(true);
        NodeManager.nodes.addAll(List.of(first, second));
        when(f.world.isChunkForceLoaded(0, 0)).thenThrow(new IllegalStateException("bad chunk"));
        NodeManager.holdNodeChunks(); NodeManager.holdNodeChunks();
        verify(f.world, atLeastOnce()).setChunkForceLoaded(2, -2, true);
        verify(f.world, times(2)).isChunkForceLoaded(0, 0);
        // A chunk that cannot be let go stays known and is tried again.
        clearInvocations(f.world);
        when(f.world.isChunkForceLoaded(2, -2)).thenThrow(new IllegalStateException("bad chunk"));
        when(second.getIsActive()).thenReturn(false);
        NodeManager.holdNodeChunks(); NodeManager.holdNodeChunks();
        verify(f.world, times(2)).isChunkForceLoaded(2, -2);
        verify(f.logger, atLeastOnce()).log(eq(java.util.logging.Level.SEVERE), contains("Failed to let go of node chunk 2, -2"), any(IllegalStateException.class));
    }

    @Test
    void aBrokenIdleNodeLeavesAStaffForceLoadAloneAfterTheFirstPass() {
        Node idle = f.nodeAt(new Location(f.world, 40, 64, -20)); NodeManager.nodes.add(idle);
        NodeManager.holdNodeChunks();
        when(f.world.isChunkForceLoaded(2, -2)).thenReturn(true);
        NodeManager.releaseChunkOf(idle);
        verify(f.world, never()).setChunkForceLoaded(2, -2, false);
    }

    @Test
    void aPassNeverLoadsAnIdleNodesChunkToValidateIt() {
        Node node = f.node; NodeManager.nodes.add(node);
        when(f.world.isChunkLoaded(0, 0)).thenReturn(false);
        try (Cycles cycles = new Cycles()) {
            f.manager.start(); cycles.tasks.get(1200L).run();
            verify(f.world, never()).getBlockAt(any(Location.class)); verify(node, never()).breakNode();
            assertTrue(NodeManager.nodes.contains(node));
        }
    }

    @Test
    void validationRemovesEveryAdjacentInvalidNodeInTheSamePass() {
        NodeManager.nodes.addAll(List.of(f.node, f.nodeAt(f.location)));
        when(f.worldBlock.getType()).thenReturn(Material.AIR);
        List<Node> invalid = List.copyOf(NodeManager.nodes);
        f.manager.validate();
        assertTrue(NodeManager.nodes.isEmpty(), "Adjacent invalid nodes must not be skipped");
        for (Node node : invalid) verify(node).breakNode();
    }

    @Test
    void locationLookupAndValidationPreserveExistingBarrierNodes() {
        NodeManager.nodes.add(f.node);
        assertSame(f.node, f.manager.getByLocation(f.location)); assertNull(f.manager.getByLocation(f.location.clone().add(1, 0, 0)));
        f.manager.validate(); assertEquals(List.of(f.node), NodeManager.nodes); verify(f.node, never()).breakNode();
    }

    @Test
    void furnitureLookupSearchesOnlyNearbyEntitiesAndReturnsItsNamespace() {
        Entity distant = mock(Entity.class), empty = mock(Entity.class), carrier = mock(Entity.class);
        CustomFurniture furniture = mock(CustomFurniture.class); when(furniture.getNamespace()).thenReturn("nodes");
        when(f.world.getEntities()).thenReturn(List.of(distant, empty, carrier));
        when(f.world.getNearbyEntities(f.location, .2, .2, .2)).thenReturn(List.of(empty, carrier));
        try (var api = mockStatic(CustomFurniture.class)) {
            api.when(() -> CustomFurniture.byAlreadySpawned(carrier)).thenReturn(furniture);
            assertEquals("nodes", f.manager.getClickedFurniture(f.worldBlock));
            api.verify(() -> CustomFurniture.byAlreadySpawned(distant), never());
            api.when(() -> CustomFurniture.byAlreadySpawned(carrier)).thenReturn(null);
            assertEquals("none", f.manager.getClickedFurniture(f.worldBlock));
        }
    }

    @Test
    void furnitureLookupAcceptsTheCollectionReturnedByBukkit() {
        Entity entity = mock(Entity.class); CustomFurniture furniture = mock(CustomFurniture.class);
        when(furniture.getNamespace()).thenReturn("nodes"); when(f.world.getEntities()).thenReturn(List.of(entity));
        when(f.world.getNearbyEntities(f.location, .2, .2, .2)).thenReturn(new HashSet<>(List.of(entity)));
        try (var api = mockStatic(CustomFurniture.class)) {
            api.when(() -> CustomFurniture.byAlreadySpawned(entity)).thenReturn(furniture);
            assertEquals("nodes", f.manager.getClickedFurniture(f.worldBlock));
        }
    }

    @Test
    void cachingReloadsBlockTypeAndPreviouslySelectedProductionMethods() {
        NodeManager.nodes.add(f.node); f.manager.cacheNodes(); assertEquals(1, f.manager.cached.size());
        NodeBlock replacement = mock(NodeBlock.class); NodeType newType = mock(NodeType.class);
        f.blocks.when(() -> BlockLoader.getByString("iron")).thenReturn(replacement);
        f.types.when(() -> TypeLoader.getByString("mine")).thenReturn(newType);
        f.methods.when(() -> PMLoader.getByString("basic")).thenReturn(f.method);
        f.manager.loadCache();
        verify(f.node).setBlock(replacement); verify(f.node).setCurrentType(newType);
        verify(f.slot).setActivePm(f.method); verify(f.node).update();
        NodeManager.nodes.clear(); f.manager.cacheNodes(); assertTrue(f.manager.cached.isEmpty());
    }

    @Test
    void aParticlePassCountsEachGuildOnceAndTracksNodesLetGo() {
        Node second = f.nodeAt(f.location), unowned = f.nodeAt(f.location), other = f.nodeAt(f.location), special = f.nodeAt(f.location), noId = f.nodeAt(f.location);
        when(unowned.getGuild()).thenReturn(null);
        Guild otherGuild = mock(Guild.class); when(otherGuild.getId()).thenReturn("OTHER"); when(other.getGuild()).thenReturn(otherGuild);
        NodeBlock specialBlock = mock(NodeBlock.class); when(specialBlock.isSpecial()).thenReturn(true); when(special.getBlock()).thenReturn(specialBlock);
        Guild idless = mock(Guild.class); when(noId.getGuild()).thenReturn(idless);
        NodeManager.nodes.addAll(List.of(f.node, second, unowned, other, special));
        assertEquals(2, NodeManager.getNodeAmount(f.guild));
        NodeManager.nodes.add(noId); // the live walk throws on a guild without an id; a pass skips it
        NodeManager.beginCountPass();
        try {
            assertEquals(2, NodeManager.getNodeAmount(f.guild)); assertEquals(1, NodeManager.getNodeAmount(otherGuild));
            assertEquals(0, NodeManager.getNodeAmount(idless)); assertEquals(0, NodeManager.getNodeAmount(null));
            when(f.node.getGuild()).thenReturn(null);
            assertEquals(2, NodeManager.getNodeAmount(f.guild), "counted once at the start of the pass");
            NodeManager.released(f.guild, f.node); assertEquals(1, NodeManager.getNodeAmount(f.guild));
            NodeManager.released(f.guild, special); NodeManager.released(null, f.node); NodeManager.released(idless, f.node);
            Guild unknown = mock(Guild.class); when(unknown.getId()).thenReturn("unknown"); NodeManager.released(unknown, f.node);
            assertEquals(1, NodeManager.getNodeAmount(f.guild)); assertEquals(0, NodeManager.getNodeAmount(unknown));
        } finally {
            NodeManager.endCountPass();
        }
        NodeManager.nodes.remove(noId); NodeManager.released(f.guild, second);
        assertEquals(1, NodeManager.getNodeAmount(f.guild), "live again once the pass ends");
    }

    @Test
    void aRealCheckThatLetsANodeGoLowersItsGuildsCountForTheRestOfThePass() {
        Cache.extraCapacity = false;
        Node first = new Node(UUID.randomUUID(), f.block, f.location, f.guild, true, 1, 0, f.type, 60, 0, 25);
        Node second = new Node(UUID.randomUUID(), f.block, f.location, f.guild, true, 1, 0, f.type, 60, 0, 25);
        NodeManager.nodes.addAll(List.of(first, second));
        assertEquals(1, NodeManager.getNodeCapacity(f.guild));
        NodeManager.beginCountPass();
        try {
            assertEquals(2, NodeManager.getNodeAmount(f.guild));
            first.check();
            assertTrue(first.isClaimable(), "over capacity, so the first node is let go");
            assertEquals(1, NodeManager.getNodeAmount(f.guild), "Node.check lowers the pass count");
            second.check();
            assertFalse(second.isClaimable(), "back within capacity, so the second node stays");
        } finally {
            NodeManager.endCountPass();
        }
    }

    @Test
    void aGuildsRightToItsNodesIsWorkedOutOncePerPassAndAgainAfterOneIsLetGo() {
        Cache.extraCapacity = false; NodeManager.extraCapacityByGuild.put("guild", 1);
        Node first = new Node(UUID.randomUUID(), f.block, f.location, f.guild, true, 1, 0, f.type, 60, 0, 25);
        Node second = new Node(UUID.randomUUID(), f.block, f.location, f.guild, true, 1, 0, f.type, 60, 0, 25);
        Node third = new Node(UUID.randomUUID(), f.block, f.location, f.guild, true, 1, 0, f.type, 60, 0, 25);
        NodeManager.nodes.addAll(List.of(first, second));
        clearInvocations(f.guild);
        first.check(); second.check();
        verify(f.guild, times(2)).isHeld();
        NodeManager.beginCountPass();
        try {
            first.check(); second.check();
            verify(f.guild, times(3)).isHeld();
        } finally {
            NodeManager.endCountPass();
        }
        NodeManager.nodes.add(third);
        NodeManager.beginCountPass();
        try {
            first.check(); second.check(); third.check();
            // Over capacity: the first node goes, then the guild is judged afresh, once for the other two.
            verify(f.guild, times(5)).isHeld();
            assertTrue(first.isClaimable()); assertFalse(second.isClaimable()); assertFalse(third.isClaimable());
        } finally {
            NodeManager.endCountPass();
        }
        second.check();
        verify(f.guild, times(6)).isHeld();
    }

    @Test
    void aParticlePassLooksUpEachNodesGuildOnceToCountAndOnceToCheck() {
        Cache.extraCapacity = false; NodeManager.extraCapacityByGuild.put("guild", 1);
        Node first = new Node(UUID.randomUUID(), f.block, f.location, f.guild, true, 1, 0, f.type, 60, 0, 25);
        Node second = new Node(UUID.randomUUID(), f.block, f.location, f.guild, true, 1, 0, f.type, 60, 0, 25);
        Node unclaimed = new Node(UUID.randomUUID(), f.block, f.location, null, false, 1, 0, f.type, 60, 0, 25);
        NodeManager.nodes.addAll(List.of(first, second, unclaimed));
        try (Cycles cycles = new Cycles()) {
            f.manager.start();
            f.factions.clearInvocations(); clearInvocations(f.guild);
            cycles.tasks.get(5L).run();
            f.factions.verify(() -> FactionManager.getGuildByString("guild"), times(4));
            verify(f.guild, times(1)).isHeld();
            verify(f.world, times(1)).spawnParticle(Particle.HAPPY_VILLAGER, new Location(f.world, 2.5, 65, 3.5), 10);
            assertFalse(first.isClaimable()); assertFalse(second.isClaimable());
        }
    }

    @Test
    void timersUseTheirIntendedCadenceAndRunParticlesChecksAndEfficiencyGrowth() {
        Node claimed = f.node, unclaimed = f.nodeAt(f.location);
        when(unclaimed.getGuild()).thenReturn(null); NodeManager.nodes.addAll(List.of(claimed, unclaimed));
        try (Cycles cycles = new Cycles()) {
            f.manager.start(); assertEquals(java.util.Set.of(5L, 600L, 1200L, 72000L), cycles.tasks.keySet());
            cycles.tasks.get(5L).run(); verify(claimed).check(f.guild); verify(unclaimed, never()).check(any());
            verify(f.world).spawnParticle(Particle.HAPPY_VILLAGER, new Location(f.world, 2.5, 65, 3.5), 10);
            cycles.tasks.get(72000L).run(); verify(claimed).growEfficiency(); verify(unclaimed).growEfficiency();
            // While SimpleFactions is not ready a pass neither checks nodes nor marks them claimable.
            net.tfminecraft.dowsing.testsupport.FactionFixture.api.when(net.tfminecraft.simplefactions.api.SimpleFactionsApi::ready).thenReturn(false);
            cycles.tasks.get(5L).run(); verify(claimed, times(1)).check(f.guild);
            verify(f.world, times(1)).spawnParticle(Particle.HAPPY_VILLAGER, new Location(f.world, 2.5, 65, 3.5), 10);
        }
    }

    @Test
    void productionCycleCompletesRealNodeOutputThenConsumesTheNextInputBatch() {
        Node node = new Node(UUID.randomUUID(), f.block, f.location, null, true, 1, 59, f.type, 0, 3, 50);
        node.setGuild(f.guild); node.setModifiedTime(30); NodeManager.nodes.add(node);
        try (Cycles cycles = new Cycles(); var droppers = mockConstruction(ItemDropper.class, (dropper, context) -> when(dropper.dropItems(node)).thenReturn(true));
             var engines = mockConstruction(NodeEngine.class, (engine, context) -> {
                 when(engine.hasBarrel(node)).thenReturn(true); when(engine.hasHopper(node)).thenReturn(true); when(engine.hasInputs(node)).thenReturn(true);
                 doAnswer(inv -> { node.setInputCounter(node.getInputCounter() + 1); return null; }).when(engine).takeInputs(node);
             })) {
            f.manager.start(); cycles.tasks.get(1200L).run();
            verify(f.world).setChunkForceLoaded(0, 0, true); verify(droppers.constructed().getFirst()).dropItems(node);
            assertEquals(29, node.getTimeLeft()); assertEquals(0, node.getCycleTime()); assertEquals(1, node.getInputCounter());
            verify(engines.constructed().getFirst()).takeInputs(node); assertTrue(node.getIsActive());
            // Neither a drop nor an input is due now; the chunk stays held only for the drain time after them.
            assertTrue(NodeManager.needsChunkNow(node));
        }
    }

    @Test
    void aSyncThatFailsPartWayIsRetriedByTheRealmCheck() {
        Faction realm = mock(Faction.class); Guild main = mock(Guild.class);
        when(realm.getOrCreateMainGuild()).thenReturn(main);
        when(f.guild.getFaction()).thenReturn(realm); when(f.node.getIsActive()).thenReturn(true);
        NodeManager.nodes.add(f.node);
        NodeManager.syncFactionNodeBenefits();
        Faction moved = mock(Faction.class); when(f.guild.getFaction()).thenReturn(moved);
        f.factions.when(FactionManager::getCopy).thenThrow(new IllegalStateException("half way"));
        assertThrows(IllegalStateException.class, NodeManager::syncIfRealmsChanged);
        f.factions.when(FactionManager::getCopy).thenReturn(new ArrayList<>(List.of(moved)));
        Guild movedMain = mock(Guild.class); when(moved.getOrCreateMainGuild()).thenReturn(movedMain);
        NodeManager.syncIfRealmsChanged();
        verify(moved).updatePrestige();
        NodeManager.syncIfRealmsChanged();
        verify(moved, times(1)).updatePrestige();
        // A node event's sync that fails with the same owners is retried too.
        f.factions.when(FactionManager::getCopy).thenThrow(new IllegalStateException("again"));
        assertThrows(IllegalStateException.class, NodeManager::requestNodeBenefitSync);
        f.factions.when(FactionManager::getCopy).thenReturn(new ArrayList<>(List.of(moved)));
        NodeManager.syncIfRealmsChanged();
        verify(moved, times(2)).updatePrestige();
        NodeManager.syncIfRealmsChanged();
        verify(moved, times(2)).updatePrestige();
    }

    @Test
    void theRealmCycleResyncsWhenReadyAndLogsAFailureInsteadOfStopping() {
        Faction realm = mock(Faction.class); Guild main = mock(Guild.class);
        when(realm.getOrCreateMainGuild()).thenReturn(main);
        f.factions.when(FactionManager::getCopy).thenReturn(new ArrayList<>(List.of(realm)));
        when(f.guild.getFaction()).thenReturn(realm); when(f.node.getIsActive()).thenReturn(true);
        NodeManager.nodes.add(f.node);
        try (Cycles cycles = new Cycles()) {
            f.manager.start();
            when(DowsingMain.plugin.nodesReady()).thenReturn(false);
            cycles.tasks.get(600L).run();
            verify(realm, never()).updatePrestige();
            when(DowsingMain.plugin.nodesReady()).thenReturn(true);
            cycles.tasks.get(600L).run();
            verify(realm).updatePrestige();
            when(f.node.getIsActive()).thenThrow(new IllegalStateException("broken node"));
            cycles.tasks.get(600L).run();
            verify(f.logger).log(eq(java.util.logging.Level.SEVERE), eq("Failed to check node realms"), any(IllegalStateException.class));
        }
    }

    @Test
    void failedOutputKeepsTheCyclePendingAndExceptionsDoNotStopOtherNodes() {
        Node inactive = f.nodeAt(f.location), unowned = f.nodeAt(f.location), broken = f.nodeAt(f.location), pending = f.node;
        when(unowned.getIsActive()).thenReturn(true); when(unowned.hasGuild()).thenReturn(false);
        when(broken.getIsActive()).thenThrow(new IllegalStateException("broken node"));
        when(pending.getIsActive()).thenReturn(true); when(pending.getTimeLeft()).thenReturn(0);
        NodeManager.nodes.addAll(List.of(inactive, unowned, broken, pending));
        try (Cycles cycles = new Cycles(); var droppers = mockConstruction(ItemDropper.class)) {
            f.manager.start(); cycles.tasks.get(1200L).run();
            verify(inactive, never()).tick(); verify(unowned, never()).tick(); verify(pending, never()).tickCycle();
            verify(droppers.constructed().getFirst()).dropItems(pending);
            verify(f.logger).log(eq(java.util.logging.Level.SEVERE), contains("Failed to process node"), any(IllegalStateException.class));
        }
    }

    @Test
    void inputFailureStopsTickingAndSuccessfulTicksUpdateMatchingOpenMenusOnly() {
        Node node = f.node; when(node.getIsActive()).thenReturn(true, true, true, false); when(node.getTimeLeft()).thenReturn(10);
        when(node.getCycleTime()).thenReturn(60); NodeManager.nodes.add(node);
        try (Cycles cycles = new Cycles()) {
            f.manager.start(); cycles.tasks.get(1200L).run(); verify(node).input(); verify(node, never()).tick();
            when(node.getIsActive()).thenReturn(true); when(node.getCycleTime()).thenReturn(1);
            cycles.bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(f.player));
            InventoryView view = mock(InventoryView.class); when(f.player.getOpenInventory()).thenReturn(view);
            when(view.getTopInventory()).thenReturn(f.inventory); f.show(f.inventory, NodeMenu.Kind.NODE);
            f.manager.currentNode.put(f.player, node); cycles.tasks.get(1200L).run();
            verify(f.lastInventory()).updateNodeView(f.player, node, f.inventory);
            f.show(f.inventory, NodeMenu.Kind.TYPE); cycles.tasks.get(1200L).run();
            f.show(f.inventory, null); cycles.tasks.get(1200L).run();
            verify(f.lastInventory(), never()).updateNodeView(any(), any(), any());
            when(view.getTopInventory()).thenReturn(null); cycles.tasks.get(1200L).run();
            verify(f.lastInventory(), never()).updateNodeView(any(), any(), any());
            f.manager.currentNode.put(f.player, f.nodeAt(f.location)); cycles.tasks.get(1200L).run();
            f.manager.currentNode.clear(); cycles.tasks.get(1200L).run();
        }
    }

    @Test
    void timedChunksAreHeldOnlyAroundDropsAndInputs() {
        NodeManager.holdNodeChunks(); // the start's first pass, before this node exists
        Node node = f.node; when(node.getIsActive()).thenReturn(true); NodeManager.nodes.add(node);
        Cache.cycleLength = 60; Cache.nodeChunkLeadMinutes = 1; Cache.nodeChunkInputLeadMinutes = 5;
        when(node.getTimeLeft()).thenReturn(100); when(node.getCycleTime()).thenReturn(10);
        NodeManager.holdNodeChunks();
        verify(f.world, never()).setChunkForceLoaded(0, 0, true);
        // A drop next pass: held now (already loaded, so no background load is needed).
        when(node.getTimeLeft()).thenReturn(1);
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, true);
        // Nothing due for a while: let go.
        when(f.world.isChunkForceLoaded(0, 0)).thenReturn(true); when(node.getTimeLeft()).thenReturn(50);
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, false);
        // An input within the input lead time, and one due this pass.
        when(f.world.isChunkForceLoaded(0, 0)).thenReturn(false); when(node.getCycleTime()).thenReturn(54);
        NodeManager.holdNodeChunks();
        verify(f.world, times(2)).setChunkForceLoaded(0, 0, true);
        when(node.getCycleTime()).thenReturn(59);
        assertTrue(NodeManager.needsChunkNow(node));
        Cache.cycleLength = null;
        assertFalse(NodeManager.needsChunkNow(node)); assertFalse(NodeManager.needsChunkSoon(node));
        // "always" keeps a producing node's chunk the whole time.
        Cache.timedNodeChunks = false;
        assertTrue(NodeManager.needsChunkNow(node));
        NodeManager.startDrain(node); Cache.timedNodeChunks = true;
        assertFalse(NodeManager.needsChunkNow(node));
    }

    @Test
    void theFirstPassAfterAStartGivesEveryProducingNodeADrainWindow() {
        Node node = f.node; when(node.getIsActive()).thenReturn(true);
        Node broken = f.nodeAt(new Location(f.world, 40, 64, -20)); when(broken.getIsActive()).thenThrow(new IllegalStateException("broken"));
        NodeManager.nodes.addAll(List.of(node, broken));
        Cache.cycleLength = 60; Cache.nodeChunkDrainMinutes = 1;
        when(node.getTimeLeft()).thenReturn(100); when(node.getCycleTime()).thenReturn(10);
        // Not due, but a restart may have left output in its hopper: held for one drain window.
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, true);
        // The window ends with an empty hopper: let go, and later passes give no new window.
        when(f.world.isChunkForceLoaded(0, 0)).thenReturn(true);
        doReturn(true).when(broken).getIsActive(); when(broken.hasGuild()).thenReturn(false);
        NodeManager.holdNodeChunks();
        verify(f.world).setChunkForceLoaded(0, 0, false);
        assertFalse(NodeManager.needsChunkNow(node));
    }

    @Test
    void aDrainKeepsTheChunkAndIsExtendedWhileTheHopperHoldsItems() {
        Node node = f.nodeAt(f.location); when(node.getIsActive()).thenReturn(true); NodeManager.nodes.add(node);
        Cache.cycleLength = 60; Cache.nodeChunkDrainMinutes = 2; Cache.nodeChunkMaxExtensions = 1;
        when(node.getTimeLeft()).thenReturn(100); when(node.getCycleTime()).thenReturn(10);
        NodeManager.startDrain(node);
        assertTrue(NodeManager.needsChunkNow(node));
        NodeManager.advanceDrains();
        assertTrue(NodeManager.needsChunkNow(node));
        // Out of time with an empty hopper (no hopper block at all): the drain ends.
        NodeManager.advanceDrains();
        assertFalse(NodeManager.needsChunkNow(node));
        // A hopper that still holds items extends it once, then it ends.
        org.bukkit.block.Hopper hopper = mock(org.bukkit.block.Hopper.class);
        org.bukkit.inventory.Inventory held = mock(org.bukkit.inventory.Inventory.class);
        when(hopper.getInventory()).thenReturn(held); when(held.isEmpty()).thenReturn(false);
        when(f.worldBlock.getType()).thenReturn(Material.HOPPER); when(f.worldBlock.getState(false)).thenReturn(hopper);
        NodeManager.startDrain(node);
        NodeManager.advanceDrains(); NodeManager.advanceDrains();
        assertTrue(NodeManager.needsChunkNow(node));
        NodeManager.advanceDrains(); NodeManager.advanceDrains();
        assertFalse(NodeManager.needsChunkNow(node));
        // An unloaded chunk or a failing check counts as an empty hopper.
        when(f.world.isChunkLoaded(0, 0)).thenReturn(false);
        assertFalse(NodeManager.hopperHoldsItems(node));
        when(f.world.isChunkLoaded(0, 0)).thenReturn(true);
        assertTrue(NodeManager.hopperHoldsItems(node));
        when(f.worldBlock.getState(false)).thenThrow(new IllegalStateException("no state"));
        assertFalse(NodeManager.hopperHoldsItems(node));
        verify(f.logger).log(eq(java.util.logging.Level.SEVERE), contains("hopper"), any(IllegalStateException.class));
        assertFalse(NodeManager.hopperHoldsItems(f.nodeAt(new Location(null, 1, 2, 3))));
        // A removed node's drain is forgotten.
        NodeManager.startDrain(node); NodeManager.nodes.remove(node);
        NodeManager.advanceDrains(); NodeManager.nodes.add(node);
        assertFalse(NodeManager.needsChunkNow(node));
    }

    @Test
    void aChunkThatIsNotLoadedYetLoadsInTheBackgroundAndIsHeldOnlyIfStillNeeded() {
        NodeManager.holdNodeChunks();
        Node node = f.node; when(node.getIsActive()).thenReturn(true); NodeManager.nodes.add(node);
        Cache.cycleLength = 60; when(node.getTimeLeft()).thenReturn(1); when(node.getCycleTime()).thenReturn(10);
        when(f.world.isChunkLoaded(0, 0)).thenReturn(false);
        java.util.concurrent.CompletableFuture<org.bukkit.Chunk> load = new java.util.concurrent.CompletableFuture<>();
        when(f.world.getChunkAtAsync(0, 0)).thenReturn(load);
        try (Cycles cycles = new Cycles()) {
            NodeManager.holdNodeChunks(); NodeManager.holdNodeChunks();
            verify(f.world, times(1)).getChunkAtAsync(0, 0);
            verify(f.world, never()).setChunkForceLoaded(0, 0, true);
            load.complete(f.chunk);
            verify(f.world).setChunkForceLoaded(0, 0, true);
            // Finished after the node stopped needing it: not held.
            java.util.concurrent.CompletableFuture<org.bukkit.Chunk> late = new java.util.concurrent.CompletableFuture<>();
            when(f.world.getChunkAtAsync(0, 0)).thenReturn(late);
            NodeManager.holdNodeChunks();
            when(node.getTimeLeft()).thenReturn(50);
            NodeManager.holdNodeChunks();
            late.complete(f.chunk);
            verify(f.world, times(1)).setChunkForceLoaded(0, 0, true);
            // A failed load is logged, and so is one that cannot even start.
            when(node.getTimeLeft()).thenReturn(1);
            java.util.concurrent.CompletableFuture<org.bukkit.Chunk> failed = new java.util.concurrent.CompletableFuture<>();
            when(f.world.getChunkAtAsync(0, 0)).thenReturn(failed);
            NodeManager.holdNodeChunks();
            failed.completeExceptionally(new IllegalStateException("disk"));
            when(f.world.getChunkAtAsync(0, 0)).thenThrow(new IllegalStateException("closed"));
            NodeManager.holdNodeChunks();
            verify(f.logger, times(2)).log(eq(java.util.logging.Level.SEVERE), contains("Failed to load node chunk 0, 0"), any(IllegalStateException.class));
        }
    }

    @Test
    void aBackgroundLoadForARemovedNodeOrAFailingChunkCheckHoldsNothing() {
        NodeManager.holdNodeChunks();
        Node node = f.node; when(node.getIsActive()).thenReturn(true); NodeManager.nodes.add(node);
        Cache.cycleLength = 60; when(node.getTimeLeft()).thenReturn(1); when(node.getCycleTime()).thenReturn(10);
        when(f.world.isChunkLoaded(0, 0)).thenReturn(false);
        java.util.concurrent.CompletableFuture<org.bukkit.Chunk> load = new java.util.concurrent.CompletableFuture<>();
        when(f.world.getChunkAtAsync(0, 0)).thenReturn(load);
        try (Cycles cycles = new Cycles()) {
            NodeManager.holdNodeChunks();
            // The node breaks before the load finishes: its chunk was let go, so the late load holds nothing.
            NodeManager.nodes.remove(node); NodeManager.releaseChunkOf(node);
            load.complete(f.chunk);
            verify(f.world, never()).setChunkForceLoaded(0, 0, true);
            // A chunk whose loaded state cannot be read is logged; the pass goes on and still produces.
            NodeManager.nodes.add(node);
            when(f.world.isChunkLoaded(0, 0)).thenThrow(new IllegalStateException("world gone"));
            NodeManager.holdNodeChunks();
            verify(f.logger).log(eq(java.util.logging.Level.SEVERE), contains("Failed to load node chunk 0, 0"), any(IllegalStateException.class));
        }
    }

    @Test
    void keepActiveChunksStayForcedAndBadEntriesAreSkipped() {
        Cache.keepActiveChunks = List.of("TFMC_Map 100 -40", "bad", "TFMC_Map x 3", "nowhere 1 2");
        try (Cycles cycles = new Cycles()) {
            cycles.bukkit.when(() -> Bukkit.getWorld("TFMC_Map")).thenReturn(f.world);
            cycles.bukkit.when(() -> Bukkit.getWorld("nowhere")).thenReturn(null);
            NodeManager.holdNodeChunks();
            verify(f.world).setChunkForceLoaded(6, -3, true);
            when(f.world.isChunkForceLoaded(6, -3)).thenReturn(true);
            Cache.keepActiveChunks = List.of();
            NodeManager.holdNodeChunks();
            verify(f.world).setChunkForceLoaded(6, -3, false);
        }
    }

    private static final class Cycles implements AutoCloseable {
        final Map<Long, Runnable> tasks = new HashMap<>();
        final MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, CALLS_REAL_METHODS);
        Cycles() {
            BukkitScheduler scheduler = mock(BukkitScheduler.class);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            when(scheduler.runTaskTimer(eq(DowsingMain.plugin), any(Runnable.class), eq(0L), anyLong())).thenAnswer(inv -> {
                tasks.put(inv.getArgument(3), inv.getArgument(1)); return mock(BukkitTask.class);
            });
            when(scheduler.runTask(eq(DowsingMain.plugin), any(Runnable.class))).thenAnswer(inv -> {
                inv.<Runnable>getArgument(1).run(); return mock(BukkitTask.class);
            });
        }
        @Override public void close() { bukkit.close(); }
    }
}
