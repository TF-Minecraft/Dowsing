package net.tfminecraft.dowsing.utils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.LogRecord;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockito.MockedStatic;

import net.tfminecraft.dowsing.Cache;
import net.tfminecraft.dowsing.Texts;
import net.tfminecraft.dowsing.objects.Level;
import net.tfminecraft.dowsing.objects.Node;
import net.tfminecraft.dowsing.objects.NodeType;
import net.tfminecraft.dowsing.objects.ProductionMethod;
import net.tfminecraft.dowsing.testsupport.Said;
import net.kyori.adventure.text.Component;
import net.tfminecraft.tlibs.TLibs;
import net.tfminecraft.tlibs.feedback.Arg;
import net.tfminecraft.tlibs.objects.api.ItemAPI;

@SuppressWarnings("deprecation")
class ItemCreatorTest {
    final Map<Field, Object> previousCache = new HashMap<>();
    Set<String> warnings, previousWarnings;
    MockedStatic<TLibs> tlibs;
    ItemAPI api;
    net.tfminecraft.tlibs.objects.api.subapi.ItemCreator provider;
    ItemCreator creator;
    Node node;
    NodeType type;
    List<Level> levels;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        for (Field field : Cache.class.getDeclaredFields()) if (Modifier.isStatic(field.getModifiers())) previousCache.put(field, field.get(null));
        Field field = ItemCreator.class.getDeclaredField("loggedInvalidPaths"); field.setAccessible(true);
        warnings = (Set<String>) field.get(null); previousWarnings = new HashSet<>(warnings); ItemCreator.clearInvalidPathWarnings();
        MockBukkit.mock(); Cache.efficiencyLossPM = 5; Cache.efficiencyLossType = 40;
        tlibs = mockStatic(TLibs.class); api = mock(ItemAPI.class);
        provider = mock(net.tfminecraft.tlibs.objects.api.subapi.ItemCreator.class);
        tlibs.when(TLibs::getItemAPI).thenReturn(api); when(api.getCreator()).thenReturn(provider);
        when(provider.getItemFromPath("v.STONE")).thenAnswer(inv -> new ItemStack(Material.STONE));
        when(provider.getItemFromPath("named")).thenAnswer(inv -> named(Material.DIAMOND, "Gem"));
        creator = new ItemCreator(); node = mock(Node.class); type = mock(NodeType.class);
        when(node.getCurrentType()).thenReturn(type); when(node.getLevel()).thenReturn(1); when(node.getNaturalYield()).thenReturn(4);
        when(node.getExtraction()).thenReturn(2); when(node.getMultiplier()).thenReturn(3); when(node.getModifiedTime()).thenReturn(60);
        when(node.getYield()).thenReturn(5); when(node.getDailyUpkeep()).thenReturn(1.25);
        when(type.getTimer()).thenReturn(60); when(type.getName()).thenReturn("Mine"); when(type.getResource()).thenReturn("iron");
        when(type.getTimeNaturalYield()).thenReturn(-2.0); when(type.getYieldNaturalYield()).thenReturn(2);
        when(type.getMenuItem()).thenAnswer(inv -> new ItemStack(Material.PAPER));
        levels = new ArrayList<>(List.of(level(List.of()), level(List.of()))); when(type.getLevels()).thenReturn(levels);
    }

    @AfterEach void tearDown() throws Exception {
        tlibs.close(); MockBukkit.unmock(); warnings.clear(); warnings.addAll(previousWarnings);
        for (var entry : previousCache.entrySet()) entry.getKey().set(null, entry.getValue());
    }

    @Test
    void itemResolutionRejectsBlankPathsAndWarnsOncePerBadProviderPath() {
        assertNull(creator.getItemFromPath(null)); assertNull(creator.getItemFromPath(" "));
        assertEquals(Material.STONE, creator.getItemFromPath("v.STONE").getType());
        when(provider.getItemFromPath("bad")).thenThrow(new IllegalArgumentException("bad syntax"));
        List<String> messages = new ArrayList<>(); Handler handler = new Handler() {
            @Override public void publish(LogRecord record) { messages.add(record.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        };
        Bukkit.getLogger().addHandler(handler);
        try {
            assertNull(creator.getItemFromPath("bad")); assertNull(creator.getItemFromPath("bad"));
            assertEquals(List.of("[Dowsing] Invalid item path: bad (bad syntax)"), messages);
            ItemCreator.clearInvalidPathWarnings(); assertNull(creator.getItemFromPath("bad")); assertEquals(2, messages.size());
        } finally { Bukkit.getLogger().removeHandler(handler); }
    }

    @Test
    void cookingPathsAreUnavailableUntilCookingRegistersItsHandler() {
        // Without a c handler TLibs hands back dirt; the drop must count as unavailable instead.
        String sugar = "c.sweetener(type=sweetener_1;origin=Sugar)";
        when(provider.getItemFromPath(sugar)).thenAnswer(inv -> new ItemStack(Material.DIRT));
        List<String> messages = new ArrayList<>(); Handler handler = new Handler() {
            @Override public void publish(LogRecord record) { messages.add(record.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        };
        Bukkit.getLogger().addHandler(handler);
        try {
            assertNull(creator.getItemFromPath(sugar)); assertNull(creator.getItemFromPath("C.sweetener(type=sweetener_1;origin=Sugar)"));
            assertNull(creator.getItemFromPath(sugar));
            assertEquals(List.of("[Dowsing] Item path needs Cooking, which is not loaded: " + sugar,
                    "[Dowsing] Item path needs Cooking, which is not loaded: C.sweetener(type=sweetener_1;origin=Sugar)"), messages);
            verify(provider, never()).getItemFromPath(anyString());
        } finally { Bukkit.getLogger().removeHandler(handler); }
        when(api.getPathHandler("c")).thenReturn(mock(net.tfminecraft.tlibs.objects.api.subapi.ItemPathHandler.class));
        when(provider.getItemFromPath(sugar)).thenAnswer(inv -> new ItemStack(Material.SUGAR));
        assertEquals(Material.SUGAR, creator.getItemFromPath(sugar).getType());
        assertEquals(Material.STONE, creator.getItemFromPath("v.STONE").getType());
    }

    @Test
    void configuredProductionMenuItemsUseFallbacksAndRenderEffectsCostsAndPrerequisites() throws Exception {
        YamlConfiguration config = yaml("material: named\nname: Advanced\nmodel_data: 123\n");
        ItemStack result = creator.createMenuItem(config, List.of("yield(2)"), List.of("v.STONE(2)"), "basic_fuel");
        assertEquals(Material.DIAMOND, result.getType()); assertEquals("Advanced", result.getItemMeta().getDisplayName());
        assertEquals(123, result.getItemMeta().getCustomModelData());
        List<String> lore = Said.lore(result);
        assertTrue(lore.contains("Base Yield: +2")); assertTrue(lore.contains("Cost:"));
        assertTrue(lore.contains("STONE x2")); assertTrue(lore.stream().anyMatch(s -> s.contains("Requires at least")));
        assertTrue(lore.contains("Efficiency: -5.0%"));
        Cache.efficiencyLossPM = 0;
        ItemStack fallback = creator.createMenuItem(yaml("material: missing\nname: Basic\n"), List.of(), List.of(), "none");
        assertEquals(Material.DIRT, fallback.getType()); assertEquals(List.of("No Effects", "No Cost"), Said.lore(fallback));
    }

    @Test
    void configuredMenuItemsDoNotMutateTheProviderTemplate() throws Exception {
        ItemStack template = named(Material.DIAMOND, "Template"); when(provider.getItemFromPath("shared")).thenReturn(template);
        ItemStack menu = creator.createMenuItem(yaml("material: shared\nname: Node\n"), List.of(), List.of(), "none");
        assertNotSame(template, menu); assertEquals("Template", template.getItemMeta().getDisplayName());
        ItemStack typeItem = creator.createTypeItemConfig(yaml("material: shared\n"));
        assertNotSame(template, typeItem); assertFalse(typeItem.getItemMeta().hasLore());
        assertEquals(Material.DIRT, creator.createTypeItemConfig(yaml("material: unavailable\n")).getType());
    }

    @Test
    void liveProductionMenusUseTheInputMultiplierAndSkipExtractionOnEmptyLand() {
        ProductionMethod pm = mock(ProductionMethod.class);
        ItemStack template = named(Material.PAPER, "Method"); when(pm.getMenuItem()).thenReturn(template);
        when(pm.getEffects()).thenReturn(List.of("yield(3)", "extraction(2)"));
        when(pm.getInputs()).thenReturn(List.of("v.STONE(2)")); when(pm.getPrerequisite()).thenReturn("basic_fuel");
        when(node.getNaturalYield()).thenReturn(0);
        List<String> lore = Said.lore(creator.updateMenuItem(node, pm));
        assertTrue(lore.contains("Base Yield: +3")); assertFalse(lore.stream().anyMatch(s -> s.contains("Extraction")));
        assertTrue(lore.contains("STONE x6")); assertTrue(lore.contains("Requires at least: Basic Fuel"));
        when(pm.getEffects()).thenReturn(List.of()); when(pm.getInputs()).thenReturn(List.of()); when(pm.getPrerequisite()).thenReturn("none");
        assertEquals(List.of("No Effects", "No Cost"), Said.lore(creator.updateMenuItem(node, pm)));
    }

    @Test
    void typeAndNaturalYieldItemsDescribeTheCurrentNode() {
        when(node.getCompleteDrop()).thenReturn(Map.of("Nothing", 1.0, "named", 3.0));
        List<String> lore = Said.lore(creator.createTypeItemNode(node, type, true));
        assertTrue(lore.contains("Time: 1h")); assertTrue(lore.contains("Yield: 5"));
        assertTrue(lore.contains("Total Upkeep: 1.25d/day")); assertTrue(lore.stream().anyMatch(s -> s.contains("75.0%")));
        assertTrue(lore.contains("Efficiency: -40.0%"));
        when(node.getModifiedTime()).thenReturn(30);
        assertTrue(Said.lore(creator.createTypeItemNode(node, type, false)).getFirst().contains("from 1h"));
        ItemStack natural = creator.createNaturalYieldItem(node);
        assertEquals(Material.EMERALD, natural.getType()); assertTrue(Said.name(natural).contains("natural yield of 4"));
        assertTrue(Said.lore(natural).contains("Current Extraction: 2 (max 4)"));
    }

    @Test
    void equalLongCycleDurationsDoNotShowAFalseTimeChange() {
        when(node.getModifiedTime()).thenReturn(Integer.valueOf(300)); when(type.getTimer()).thenReturn(Integer.valueOf(300));
        assertEquals("Time: 5h", Said.lore(creator.createTypeItemNode(node, type, false)).getFirst());
    }

    @Test
    void upgradeAndDowngradePreviewsIncludeEveryConfiguredEffectDirection() {
        levels.set(0, level(List.of("yield(2)", "yield_percent(10)", "time_modifier(-5)", "prestige(1)", "extraction(1)", "upkeep(2)", "other(1)")));
        levels.set(1, level(List.of("yield(3)", "yield_percent(20)", "time_modifier(-10)", "prestige(2)", "extraction(2)", "upkeep(3)", "other(2)")));
        List<Component> up = creator.getUpgradeDownGradeFormatted(node, "upgrade");
        assertTrue(up.containsAll(line("base-yield", "better", "2->3"))); assertTrue(up.containsAll(line("yield", "better", "10%->20%")));
        assertTrue(up.containsAll(line("time-modifier", "better", "-5.0%->-10.0%"))); assertTrue(up.containsAll(line("prestige", "better", "1->2")));
        assertTrue(up.containsAll(line("extraction", "better", "1->2"))); assertTrue(up.containsAll(line("upkeep", "worse", "2.0d->3.0d")));
        when(node.getLevel()).thenReturn(2);
        List<Component> down = creator.getUpgradeDownGradeFormatted(node, "downgrade");
        assertTrue(down.containsAll(line("yield", "worse", "20%->10%"))); assertTrue(down.containsAll(line("time-modifier", "worse", "-10.0%->-5.0%")));
        List<Component> unchanged = creator.getUpgradeDownGradeFormatted(node, "upgrade");
        assertTrue(unchanged.containsAll(line("yield", "same", "20%"))); assertTrue(unchanged.containsAll(line("time-modifier", "same", "-10.0%")));
        when(node.getLevel()).thenReturn(1); when(node.getNaturalYield()).thenReturn(0);
        assertFalse(Said.plain(creator.getUpgradeDownGradeFormatted(node, "downgrade")).stream().anyMatch(s -> s.contains("Extraction")));
        levels.set(0, level(List.of())); levels.set(1, level(List.of()));
        assertEquals(List.of("Base Yield: 0", "Time Modifier: 0.0%"), Said.plain(creator.getUpgradeDownGradeFormatted(node, "other")));
    }

    @Test
    void comparisonsColorEachDirectionAndRecognizeEqualLargeValues() {
        assertEquals(line("base-yield", "same", "1"), creator.compare("stats.base-yield", 1, 1, "1", "1", true));
        assertEquals(line("base-yield", "better", "1->2"), creator.compare("stats.base-yield", 1, 2, "1", "2", true));
        assertEquals(line("base-yield", "worse", "2->1"), creator.compare("stats.base-yield", 2, 1, "2", "1", true));
        assertEquals(line("upkeep", "worse", "1.0d->2.0d"), creator.compare("stats.upkeep", 1, 2, "1.0d", "2.0d", false));
        assertEquals(line("upkeep", "better", "2.0d->1.0d"), creator.compare("stats.upkeep", 2, 1, "2.0d", "1.0d", false));
        assertEquals(line("base-yield", "same", "300"), creator.compare("stats.base-yield", Integer.valueOf(300), Integer.valueOf(300), "300", "300", true));
    }

    @Test
    void formattingHandlesTimesPercentagesDropsAndCosts() {
        assertEquals("0m", creator.formatTime(0)); assertEquals("5m", creator.formatTime(5));
        assertEquals("1h", creator.formatTime(60)); assertEquals("2h 5m", creator.formatTime(125));
        assertEquals("+2.0", creator.formatTimeModifier(2.0)); assertEquals("-2.0", creator.formatTimeModifier(-2.0));
        assertEquals("0", creator.formatYieldPercent(null)); assertEquals("2", creator.formatYieldPercent(2.0));
        assertEquals("2.5", creator.formatYieldPercent(2.5));
        assertEquals(List.of("Nothing 25.0%"), Said.plain(creator.getFormattedDrop("Nothing", 1.0, 4.0)));
        assertEquals(List.of("Gem 75.0%"), Said.plain(creator.getFormattedDrop("named", 3.0, 4.0)));
        assertEquals(List.of("STONE x6"), Said.plain(creator.getFormattedCost("v.STONE(2)", 3)));
        assertEquals(List.of("bad"), Said.plain(creator.getFormattedCost("bad", 1)));
    }

    @Test
    void formattingCoversEveryEffectAndBothPositiveAndNegativeModifiers() {
        Map<String, List<Component>> cases = Map.ofEntries(
                Map.entry("time_modifier(5)", line("time-modifier", "worse", "+5.0%")), Map.entry("time_modifier(-5)", line("time-modifier", "better", "-5.0%")),
                Map.entry("yield(2)", line("base-yield", "better", "+2")), Map.entry("yield(-2)", line("base-yield", "worse", "-2")),
                Map.entry("yield_percent(2.5)", line("yield", "better", "+2.5%")), Map.entry("yield_percent(-2)", line("yield", "worse", "-2%")),
                Map.entry("max_yield(1)", line("max-yield", "same", "1")),
                Map.entry("prestige(2)", line("prestige", "same", "+2")), Map.entry("prestige(-2)", line("prestige", "worse", "-2")),
                Map.entry("extraction(2)", line("extraction", "same", "+2")), Map.entry("extraction(-2)", line("extraction", "worse", "-2")),
                Map.entry("upkeep(1.234)", line("upkeep", "same", "1.23d")));
        cases.forEach((effect, expected) -> assertEquals(expected, creator.getFormattedEffect(effect), effect));
        Map.of("add_drop(Nothing,2)", "Added Drop: Nothing (Weight: 2.0)", "add_drop(named,2)", "Added Drop: Gem (Weight: 2.0)",
                "add_drop(bad)", "add_drop(bad)", "other(2)", "other(2)")
                .forEach((effect, expected) -> assertEquals(List.of(expected), Said.plain(creator.getFormattedEffect(effect)), effect));
    }

    @Test
    void fractionalPrestigeAcceptedByProductionAlsoWorksInItsMenuAndUpgradePreview() {
        assertEquals(line("prestige", "same", "+0.5"), creator.getFormattedEffect("prestige(0.5)"));
        levels.set(0, level(List.of("prestige(0.5)"))); levels.set(1, level(List.of("prestige(1.25)")));
        assertTrue(Said.plain(creator.getUpgradeDownGradeFormatted(node, "upgrade")).stream().anyMatch(s -> s.contains("0.5->1.25")));
    }

    @Test
    void itemNamesUseProviderNamesMagicLabelsAndUsefulFallbacks() {
        assertEquals("", creator.getItemName(null)); assertEquals("", creator.getItemName(" "));
        assertEquals("Nothing", creator.getItemName("nothing")); assertEquals("Gem", creator.getItemName("named"));
        assertEquals("STONE", creator.getItemName("v.STONE")); assertEquals("Missing Item", creator.getItemName("v.missing_item"));
        when(provider.getItemFromPath("plain")).thenAnswer(inv -> new ItemStack(Material.DIAMOND));
        assertEquals("Diamond", creator.getItemName("plain")); assertEquals("missing", creator.getItemName("missing"));
        try (var names = mockStatic(ArtifactDropNames.class)) {
            names.when(() -> ArtifactDropNames.isMagicPath("magic.artifact")).thenReturn(true);
            names.when(() -> ArtifactDropNames.label("magic.artifact")).thenReturn("Random Artifact");
            assertEquals("Random Artifact", creator.getItemName("magic.artifact"));
        }
    }

    /** A line of the menu with its value in the colour for better, worse or neither. */
    private static List<Component> line(String key, String tone, String value) {
        List<Component> line = Texts.lore("stats." + key, Texts.part("value", "stats." + tone, Arg.text("value", value)));
        assertEquals(1, line.size()); assertTrue(Said.plain(line).getFirst().endsWith(": " + value)); return line;
    }
    private static Level level(List<String> effects) { Level level = mock(Level.class); when(level.getEffects()).thenReturn(effects); return level; }
    private static YamlConfiguration yaml(String text) throws Exception { YamlConfiguration config = new YamlConfiguration(); config.loadFromString(text); return config; }
    private static ItemStack named(Material material, String name) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta(); meta.setDisplayName(name); item.setItemMeta(meta); return item;
    }
}
