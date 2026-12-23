package net.tfminecraft.dowsing.managers;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockito.MockedStatic;

import dev.lone.itemsadder.api.CustomStack;
import net.tfminecraft.dowsing.Cache;
import net.tfminecraft.dowsing.DowsingMain;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.tfminecraft.dowsing.managers.NodeMenu.Kind;
import net.tfminecraft.dowsing.objects.Level;
import net.tfminecraft.dowsing.objects.Node;
import net.tfminecraft.dowsing.objects.NodeBlock;
import net.tfminecraft.dowsing.objects.NodeSlot;
import net.tfminecraft.dowsing.objects.NodeType;
import net.tfminecraft.dowsing.objects.ProductionMethod;
import net.tfminecraft.dowsing.testsupport.Said;
import net.tfminecraft.dowsing.utils.Database;
import net.tfminecraft.dowsing.utils.ItemCreator;
import net.tfminecraft.simplefactions.guild.Guild;

@SuppressWarnings("deprecation")
class InventoryManagerTest {
    final Map<Field, Object> previousCache = new HashMap<>();
    List<Node> previousNodes;
    HashMap<String, Integer> previousCapacity;
    int previousMaxCapacity;
    DowsingMain previousPlugin;
    ServerMock server;
    PlayerMock player;
    InventoryManager manager;
    MockedStatic<CustomStack> custom;
    CustomStack icon;
    Node node;
    NodeBlock block;
    NodeType type;
    NodeSlot slot;
    ProductionMethod method;
    Guild guild;
    Location location;

    @BeforeEach void setUp() throws Exception {
        for (Field field : Cache.class.getDeclaredFields()) if (Modifier.isStatic(field.getModifiers())) previousCache.put(field, field.get(null));
        previousNodes = NodeManager.nodes; previousCapacity = NodeManager.extraCapacityByGuild;
        previousMaxCapacity = net.tfminecraft.simplefactions.Cache.maxExtraNodeCapacity; previousPlugin = DowsingMain.plugin;
        server = MockBukkit.mock(); player = server.addPlayer("Viewer"); location = new Location(server.addSimpleWorld("world"), 1, 64, 2);
        DowsingMain.plugin = mock(DowsingMain.class); when(DowsingMain.plugin.getServer()).thenReturn(server);
        NodeManager.nodes = new ArrayList<>(); NodeManager.extraCapacityByGuild = new HashMap<>();
        net.tfminecraft.simplefactions.Cache.maxExtraNodeCapacity = 3;
        Cache.cycleLength = 60; Cache.refundPercentage = 0.8; Cache.naturalYieldEnabled = false;
        custom = mockStatic(CustomStack.class); icon = mock(CustomStack.class);
        when(icon.getItemStack()).thenAnswer(inv -> new ItemStack(Material.PAPER)); custom.when(() -> CustomStack.getInstance(anyString())).thenReturn(icon);
        manager = new InventoryManager(); manager.ic = mock(ItemCreator.class);
        when(manager.ic.createTypeItemNode(any(), any(), anyBoolean())).thenAnswer(inv -> named(Material.IRON_INGOT, "Mine", List.of("details")));
        when(manager.ic.updateMenuItem(any(), any())).thenAnswer(inv -> ((ProductionMethod) inv.getArgument(1)).getMenuItem());
        when(manager.ic.createNaturalYieldItem(any())).thenAnswer(inv -> named(Material.EMERALD, "Natural yield", List.of()));
        when(manager.ic.getUpgradeDownGradeFormatted(any(), anyString())).thenReturn(List.of(Component.text("effects")));
        when(manager.ic.formatTime(anyInt())).thenAnswer(inv -> inv.getArgument(0) + "m");
        when(manager.ic.getFormattedCost(anyString(), anyInt())).thenAnswer(inv -> List.of(Component.text("Drop " + inv.getArgument(0))));
        node = mock(Node.class); block = mock(NodeBlock.class); type = mock(NodeType.class); slot = mock(NodeSlot.class); method = mock(ProductionMethod.class); guild = mock(Guild.class);
        when(node.getGuild()).thenReturn(guild); when(node.hasGuild()).thenReturn(true); when(node.getLoc()).thenReturn(location);
        when(guild.getId()).thenReturn("guild"); when(guild.getName()).thenReturn("Builders"); when(guild.getLeader()).thenReturn("Leader");
        when(node.getBlock()).thenReturn(block); when(node.getCurrentType()).thenReturn(type); when(node.getLevel()).thenReturn(1);
        when(node.getCapacity()).thenReturn(2); when(node.getMultiplier()).thenReturn(1); when(node.getCostIncrease()).thenReturn(1.0);
        when(node.getNaturalYield()).thenReturn(3); when(node.getNodeCapacityCost()).thenReturn(1250.0);
        when(node.getTimeLeft()).thenReturn(30); when(node.getCycleTime()).thenReturn(20);
        when(block.getResource()).thenReturn("Iron"); when(block.isTransferable()).thenReturn(true); when(block.isBreakable()).thenReturn(true);
        when(block.getTypes()).thenReturn(List.of(type)); when(type.getId()).thenReturn("mine"); when(type.getResource()).thenReturn("Iron");
        when(type.getMaxLevel()).thenReturn(2); when(type.getSlots()).thenReturn(List.of(slot));
        when(slot.getId()).thenReturn("fuel"); when(slot.getSlot()).thenReturn(10); when(slot.getPms()).thenReturn(List.of(method));
        when(slot.getActivePm()).thenReturn(method); when(method.getId()).thenReturn("basic");
        ItemStack methodItem = named(Material.COAL, "Basic", List.of("input")); when(method.getMenuItem()).thenReturn(methodItem);
        Level one = mock(Level.class), two = mock(Level.class); when(one.getCost()).thenReturn(10.0); when(two.getCost()).thenReturn(20.0);
        when(type.getLevels()).thenReturn(List.of(one, two));
    }

    @AfterEach void tearDown() throws Exception {
        custom.close(); MockBukkit.unmock(); DowsingMain.plugin = previousPlugin;
        NodeManager.nodes = previousNodes; NodeManager.extraCapacityByGuild = previousCapacity;
        net.tfminecraft.simplefactions.Cache.maxExtraNodeCapacity = previousMaxCapacity;
        for (var entry : previousCache.entrySet()) entry.getKey().set(null, entry.getValue());
    }

    @Test
    void nodeViewBuildsItsButtonsAndFillsUnusedSlots() {
        manager.nodeView(player, node); Inventory inventory = player.getOpenInventory().getTopInventory();
        assertEquals("Iron Node", Said.plain(player.getOpenInventory().title())); assertChoices(inventory, Kind.NODE, null, null); assertEquals(27, inventory.getSize());
        assertEquals(Material.IRON_INGOT, inventory.getItem(9).getType()); assertEquals(Material.COAL, inventory.getItem(10).getType());
        assertEquals(Material.EMERALD, inventory.getItem(0).getType()); assertEquals(Material.NETHER_STAR, inventory.getItem(24).getType());
        assertTrue(Said.name(inventory.getItem(6)).contains("Transfer Node"));
        assertEquals("Delete Node", Said.name(inventory.getItem(18)));
        assertEquals("Inactive", Said.name(inventory.getItem(17)));
        for (ItemStack item : inventory.getContents()) assertNotNull(item);
        assertEquals(Material.GRAY_STAINED_GLASS_PANE, inventory.getItem(1).getType());
        verify(manager.ic).updateMenuItem(node, method);
    }

    @Test
    void protectedNodesHideUnavailableButtonsAndAdminsCanSeeDelete() {
        when(node.getNaturalYield()).thenReturn(0); when(block.isTransferable()).thenReturn(false); when(block.isBreakable()).thenReturn(false);
        net.tfminecraft.simplefactions.Cache.maxExtraNodeCapacity = 0;
        manager.nodeView(player, node); Inventory inventory = player.getOpenInventory().getTopInventory();
        for (int index : new int[]{0, 6, 18, 24}) assertEquals(Material.GRAY_STAINED_GLASS_PANE, inventory.getItem(index).getType());
        player.setOp(true); manager.nodeView(player, node);
        assertEquals("Delete Node", Said.name(player.getOpenInventory().getTopInventory().getItem(18)));
    }

    @Test
    void productionMethodMenuHighlightsOnlyTheCurrentChoice() {
        ProductionMethod alternative = mock(ProductionMethod.class); when(alternative.getId()).thenReturn("advanced");
        ItemStack alternativeItem = named(Material.DIAMOND, "Advanced", List.of("input")); when(alternative.getMenuItem()).thenReturn(alternativeItem);
        when(slot.getPms()).thenReturn(List.of(method, alternative));
        manager.slotView(player, node, slot); Inventory inventory = player.getOpenInventory().getTopInventory();
        assertEquals("Iron Node: Fuel", Said.plain(player.getOpenInventory().title()));
        assertChoices(inventory, Kind.SLOT, "basic", "advanced");
        ItemMeta current = inventory.getItem(0).getItemMeta();
        assertEquals(1, current.getEnchantLevel(Enchantment.UNBREAKING)); assertTrue(current.hasItemFlag(ItemFlag.HIDE_ENCHANTS));
        assertTrue(Said.lore(inventory.getItem(0)).contains("Current")); assertFalse(inventory.getItem(1).getItemMeta().hasEnchants());
        assertEquals("Back", Said.name(inventory.getItem(26)));
        assertFalse(method.getMenuItem().getItemMeta().hasEnchants());
        for (ItemStack item : inventory.getContents()) assertNotNull(item);
    }

    @Test
    void typeMenuHighlightsCurrentTypeMatchingNaturalResourcesAndBiomeRestrictions() throws Exception {
        NodeType other = mock(NodeType.class); when(other.getId()).thenReturn("other"); when(other.getResource()).thenReturn("Gold");
        when(other.getBiomes()).thenReturn(List.of("DESERT", "BADLANDS")); when(block.getTypes()).thenReturn(List.of(type, other));
        Cache.naturalYieldEnabled = true;
        try (var databases = mockConstruction(Database.class, (db, context) -> {
            when(db.hasResource(location.getChunk())).thenReturn(true); when(db.getResource(location.getChunk())).thenReturn("iron.3");
        })) {
            manager.typeView(player, node); Inventory inventory = player.getOpenInventory().getTopInventory();
            assertEquals("Iron Node: Type", Said.plain(player.getOpenInventory().title()));
            assertChoices(inventory, Kind.TYPE, "mine", "other");
            assertTrue(Said.lore(inventory.getItem(0)).contains("Natural yield detected!"));
            assertTrue(Said.lore(inventory.getItem(0)).contains("Current"));
            assertFalse(inventory.getItem(1).getItemMeta().hasEnchants());
            assertTrue(Said.lore(inventory.getItem(1)).contains("■ Desert"));
            assertEquals("Back", Said.name(inventory.getItem(26)));
            for (ItemStack item : inventory.getContents()) assertNotNull(item);
        }
    }

    @Test
    void typeMenuStillOpensWithoutResourceDataOrAfterReadErrors() throws Exception {
        Cache.naturalYieldEnabled = true;
        try (var databases = mockConstruction(Database.class)) {
            manager.typeView(player, node);
            assertFalse(Said.lore(player.getOpenInventory().getTopInventory().getItem(0)).contains("Natural yield detected!"));
        }
        try (var databases = mockConstruction(Database.class, (db, context) -> when(db.hasResource(any())).thenThrow(new IOException("unavailable")))) {
            manager.typeView(player, node); assertEquals(27, player.getOpenInventory().getTopInventory().getSize());
        }
        Cache.naturalYieldEnabled = false; manager.typeView(player, node);
        assertEquals(27, player.getOpenInventory().getTopInventory().getSize());
    }

    @Test
    void confirmationViewContainsBothChoicesAndSafeFiller() {
        manager.confirmView(player); Inventory inventory = player.getOpenInventory().getTopInventory();
        assertEquals("Confirm Action", Said.plain(player.getOpenInventory().title())); assertChoices(inventory, Kind.CONFIRM, null, null);
        assertEquals(Material.GREEN_CONCRETE, inventory.getItem(11).getType()); assertEquals("Confirm", Said.name(inventory.getItem(11)));
        assertEquals(Material.RED_CONCRETE, inventory.getItem(15).getType()); assertEquals("Cancel", Said.name(inventory.getItem(15)));
        for (ItemStack item : inventory.getContents()) assertNotNull(item);
    }

    @Test
    void updatesIgnoreSmallInventoriesAndRefreshAllLiveStatistics() {
        Inventory small = server.createInventory(null, 9); manager.updateNodeView(player, node, small);
        assertTrue(small.isEmpty());
        Inventory inventory = server.createInventory(null, 27); manager.updateNodeView(player, node, inventory);
        assertEquals(Material.EMERALD, inventory.getItem(0).getType()); assertEquals(Material.COAL, inventory.getItem(10).getType());
        when(node.getNaturalYield()).thenReturn(0); when(node.getIsActive()).thenReturn(true);
        manager.updateNodeView(player, node, inventory);
        assertTrue(inventory.getItem(0) == null || inventory.getItem(0).getType() == Material.AIR || inventory.getItem(0).getType() == Material.GRAY_STAINED_GLASS_PANE);
        assertEquals("Active", Said.name(inventory.getItem(17)));
    }

    @Test
    void liveUpdatesPreserveDeletionRestrictionsAndClearUnavailableCapacityPurchases() {
        manager.nodeView(player, node); Inventory inventory = player.getOpenInventory().getTopInventory();
        when(block.isBreakable()).thenReturn(false); net.tfminecraft.simplefactions.Cache.maxExtraNodeCapacity = 0;
        manager.updateNodeView(player, node, inventory);
        assertAll(() -> assertEquals(Material.GRAY_STAINED_GLASS_PANE, inventory.getItem(18).getType()),
                () -> assertEquals(Material.GRAY_STAINED_GLASS_PANE, inventory.getItem(24).getType()));
    }

    @Test
    void ownershipCapacityAndCostItemsDistinguishUnderAtAndOverCapacity() {
        assertTrue(Said.lore(manager.createGlobe(node)).contains("Nodes: 0/2"));
        NodeManager.nodes.add(node); when(node.getCapacity()).thenReturn(1);
        assertTrue(Said.lore(manager.createGlobe(node)).contains("Nodes: 1/1"));
        when(node.getCapacity()).thenReturn(0); when(node.getCostIncrease()).thenReturn(1.5);
        List<String> lore = Said.lore(manager.createGlobe(node));
        assertTrue(lore.contains("Nodes: 1/0")); assertTrue(lore.stream().anyMatch(s -> s.contains("50.0%")));
        assertEquals("Belongs to: Builders", Said.name(manager.createGlobe(node)));
        assertTrue(Said.lore(manager.createCapacityButton(node)).contains("Cost: 1250.0d"));
        assertEquals("Back", Said.name(manager.createBackButton()));
        assertTrue(Said.lore(manager.createDeleteButton()).contains("Cannot be undone"));
    }

    @Test
    void cycleResultAndStatusItemsExplainEmptyResultsErrorsAndPendingRefunds() {
        assertTrue(Said.lore(manager.createCycle(node)).contains("Nothing"));
        when(node.getLastResult()).thenReturn(Map.of("v.STONE", 3));
        assertTrue(Said.lore(manager.createCycle(node)).contains("Drop v.STONE(3)"));
        assertEquals("Inactive", Said.name(manager.createStatus(node)));
        when(node.getErrors()).thenReturn(List.of(Component.text("missing barrel")));
        assertEquals(List.of("missing barrel"), Said.lore(manager.createStatus(node)));
        when(node.hasPendingRefund()).thenReturn(true); ItemStack retry = manager.createStatus(node);
        assertEquals("Retry Refund", Said.name(retry));
        assertTrue(Said.lore(retry).stream().anyMatch(s -> s.contains("click to retry")));
        when(node.getIsActive()).thenReturn(true);
        double[] efficiencies = {0, 20, 40, 60, 80}; NamedTextColor[] colors = {NamedTextColor.DARK_RED, NamedTextColor.RED, NamedTextColor.YELLOW, NamedTextColor.GREEN, NamedTextColor.DARK_GREEN};
        for (int index = 0; index < efficiencies.length; index++) {
            when(node.getEfficiency()).thenReturn(efficiencies[index]);
            List<String> lore = Said.lore(manager.createStatus(node));
            assertTrue(lore.contains("Time until next output: 30m")); assertTrue(lore.contains("Time until next input: 40m"));
            assertTrue(manager.createStatus(node).getItemMeta().lore().get(3).contains(Component.text(String.format("%.2f%%", efficiencies[index]), colors[index]), Component.EQUALS));
        }
    }

    @Test
    void upgradeAndDowngradeItemsDescribeCostsRefundsAndBoundaryLevels() {
        when(node.getCostIncrease()).thenReturn(1.5);
        List<String> upgrade = Said.lore(manager.createUpgrade(node));
        assertTrue(upgrade.contains("Upgrade to level 2: 30.0d")); assertTrue(upgrade.contains("Click to upgrade")); assertTrue(upgrade.contains("effects"));
        assertTrue(Said.lore(manager.createDowngrade(node)).contains("Lowest level"));
        when(node.getLevel()).thenReturn(2);
        assertTrue(Said.lore(manager.createUpgrade(node)).contains("Max level"));
        List<String> downgrade = Said.lore(manager.createDowngrade(node));
        assertTrue(downgrade.contains("Refunds: 16.0d (80.0%)")); assertTrue(downgrade.contains("Click to downgrade"));
    }

    @Test
    void itemHelpersPreserveNamesAndExposeUnavailableItemsAdderDefinitions() {
        assertEquals("Named", manager.createItemStack(Material.STONE, Component.text("Named")).getItemMeta().getDisplayName());
        assertEquals(Material.PAPER, manager.getItemsAdderItem("available").getType());
        custom.when(() -> CustomStack.getInstance("missing")).thenReturn(null);
        assertNull(manager.getItemsAdderItem("missing"));
    }

    @Test
    void aNodeMenuIsKnownByItsHolder() {
        Inventory other = mock(Inventory.class), ours = mock(Inventory.class); NodeMenu menu = new NodeMenu(Kind.TYPE, Component.empty());
        when(ours.getHolder(false)).thenReturn(menu);
        assertNull(NodeMenu.of(null)); assertNull(NodeMenu.of(other)); assertSame(menu, NodeMenu.of(ours));
    }

    @Test
    void closingAllMenusLeavesOtherWindowsOpen() {
        Inventory other = mock(Inventory.class), ours = mock(Inventory.class); NodeMenu menu = new NodeMenu(Kind.TYPE, Component.empty());
        when(ours.getHolder(false)).thenReturn(menu);
        Player choosing = mock(Player.class, RETURNS_DEEP_STUBS), crafting = mock(Player.class, RETURNS_DEEP_STUBS);
        when(choosing.getOpenInventory().getTopInventory()).thenReturn(ours);
        when(crafting.getOpenInventory().getTopInventory()).thenReturn(other);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(choosing, crafting));
            NodeMenu.closeAll();
        }
        verify(choosing).closeInventory(); verify(crafting, never()).closeInventory();
    }

    @Test
    void choicesStillShowTheirMarksWhenTheServerSilencedTheirOwnLore() {
        ItemStack bare = named(Material.COAL, "Basic", List.of()); when(method.getMenuItem()).thenReturn(bare);
        manager.slotView(player, node, slot);
        assertEquals(List.of("", "Current"), Said.lore(player.getOpenInventory().getTopInventory().getItem(0)));
    }

    private static void assertChoices(Inventory inventory, Kind kind, String first, String second) {
        NodeMenu menu = (NodeMenu) inventory.getHolder();
        assertTrue(menu.is(kind)); assertEquals(first, menu.choice(0)); assertEquals(second, menu.choice(1)); assertNull(menu.choice(26));
    }

    private static ItemStack named(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta(); meta.setDisplayName(name); meta.setLore(lore); item.setItemMeta(meta); return item;
    }
}
