package net.tfminecraft.dowsing;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Logger;
import java.util.regex.*;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.tfminecraft.dowsing.testsupport.Said;
import net.tfminecraft.tlibs.feedback.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class TextsTest {
    static final Pattern KEY = Pattern.compile("\"([a-z-]+\\.(?!yml\")[a-z-]+)\"");
    static final Set<String> SETTINGS = Set.of("text", "subtitle", "type", "theme", "prefix", "channel", "sound");
    static final Set<String> SENT = Set.of("dowsing", "node", "change", "refund", "money", "command");
    static final Set<String> ALWAYS = Set.of("node.lost", "node.broke", "node.spilled", "node.spilled-one",
            "refund.needed", "refund.pending", "money.pending");

    @TempDir Path dir;
    final Plugin plugin = mock(Plugin.class);
    final Player player = mock(Player.class);

    @BeforeEach void messages() throws IOException {
        when(plugin.getName()).thenReturn("Dowsing"); when(plugin.getDataFolder()).thenReturn(dir.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("DowsingTextsTest")); when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(plugin.getResource(anyString())).thenAnswer(call -> TextsTest.class.getResourceAsStream("/" + call.getArgument(0)));
        load("");
    }
    @AfterEach void shippedTexts() throws IOException { load(""); }

    void load(String live) throws IOException { Files.writeString(dir.resolve("messages.yml"), live); Texts.load(plugin); }

    static YamlConfiguration shipped() {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(TextsTest.class.getResourceAsStream("/messages.yml"), StandardCharsets.UTF_8));
    }
    static Set<String> keys() {
        YamlConfiguration yaml = shipped(); Set<String> keys = new TreeSet<>();
        for (String group : yaml.getKeys(false)) for (String key : yaml.getConfigurationSection(group).getKeys(false)) keys.add(group + "." + key);
        return keys;
    }
    static boolean isSent(String key) { return SENT.contains(key.substring(0, key.indexOf('.'))); }

    @Test void everyKeyInCodeExistsAndEveryKeyInTheFileIsUsed() throws IOException {
        Set<String> used = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                // Texts.java only repeats keys that others send; loaders read config paths, which look the same.
                if (file.endsWith("Texts.java")) continue;
                String code = Files.readString(file);
                if (!code.contains("Texts.") && !code.contains("notifyGuild(")) continue;
                Matcher key = KEY.matcher(code);
                while (key.find()) used.add(key.group(1));
            }
        }
        used.removeIf(key -> key.equals("dowsing.admin"));
        assertEquals(keys(), used); assertTrue(keys().containsAll(ALWAYS));
        YamlConfiguration yaml = shipped();
        for (String key : keys()) assertEquals(isSent(key), yaml.isSet(key + ".type"), key + " type");
        assertEquals(List.of(), Texts.problems());
    }

    @Test void noTextIsNamedLikeASetting() {
        YamlConfiguration yaml = shipped();
        for (String key : yaml.getKeys(true)) {
            ConfigurationSection section = yaml.getConfigurationSection(key);
            if (section != null && !section.isSet("text")) assertTrue(Collections.disjoint(SETTINGS, section.getKeys(false)), key);
        }
    }

    @Test void channelsAndSoundsFollowTheTypeAndNoTextNamesThePlugin() {
        YamlConfiguration yaml = shipped(); PluginMessages messages = PluginMessages.bundled(DowsingMain.class);
        for (String key : keys()) {
            if (!isSent(key)) continue;
            Message message = messages.get(key, MessageType.INFO); MessageType type = message.type();
            boolean bar = Set.of("dowsing.nothing", "dowsing.no-stir").contains(key);
            assertEquals(bar, type == MessageType.DENIED, key);
            assertEquals(Set.of(bar ? Channel.ACTION_BAR : Channel.CHAT), message.channels(), key);
            // No text had a sound of its own; the plugin plays them.
            if (type == MessageType.ERROR) assertEquals("none", yaml.getString(key + ".sound"), key);
            assertTrue(type != MessageType.STAFF || key.startsWith("command."), key);
            assertFalse(message.plain().contains("[Dowsing]"), key);
            if (bar) assertTrue(yaml.getString(key + ".text").contains("<denied>") && yaml.getString(key + ".text").contains("<text>"), key);
        }
    }

    @Test void blankTextsAreNotShownUnlessMoneyItemsOrANodeAreInvolved() throws IOException {
        for (String blank : List.of("", " ")) {
            YamlConfiguration live = new YamlConfiguration(); for (String key : keys()) live.set(key, blank);
            load(live.saveToString());
            for (String key : keys()) {
                Said.forget(); Texts.send(player, key, Texts.name("resource", "Iron"), Arg.text("place", "1, 2, 3"), Arg.text("count", 2));
                assertEquals(ALWAYS.contains(key) ? 1 : 0, Said.to(player).size(), key);
            }
            assertEquals(List.of(), Texts.lore("menu.selected"));
        }
        Said.forget(); load("node: {broke: 'Gone.'}"); Texts.send(player, "node.broke"); assertEquals(List.of("Gone."), Said.to(player));
    }

    @Test void losingTwoNodesAtOnceIsToldTwice() {
        for (int node = 0; node < 2; node++) Texts.send(player, "node.lost", Texts.name("resource", "Iron"));
        assertEquals(List.of("You lost control of the Iron Node!", "You lost control of the Iron Node!"), Said.to(player));
    }

    @Test void aTextThatFailsNeverStopsWhatCameWithIt() {
        Arg broken = null;
        assertDoesNotThrow(() -> Texts.send(player, "node.created", broken)); Said.nothing(player);
        assertEquals(List.of(), Texts.lore("menu.selected", broken)); assertEquals("", Texts.plain("stats.nothing", broken));
        assertEquals(Component.empty(), Texts.item("menu.delete", broken)); assertEquals(Component.empty(), Texts.title("menu.confirm", broken));
        assertDoesNotThrow(() -> Texts.part("value", "stats.same", broken));
    }

    @Test void aFileThatCannotBeUsedLeavesTheShippedTexts() {
        Plugin failing = mock(Plugin.class); when(failing.getDataFolder()).thenThrow(new IllegalStateException("no folder"));
        assertDoesNotThrow(() -> Texts.load(failing));
        Texts.send(player, "node.created"); assertEquals(List.of("Node created."), Said.to(player));
    }

    @Test void namesKeepTheColoursTheyWereGivenAndNothingElse() {
        String typed = "<red>&cAsh<click:run_command:/x>#ff0000";
        String shown = LegacyComponentSerializer.legacySection().serialize(Texts.item("menu.node", Texts.name("resource", "§6" + typed)));
        assertTrue(shown.contains("§6" + typed), shown);
        assertEquals(" Node", Said.plain(Texts.item("menu.node", Texts.name("resource", null))));
        assertEquals(" Node", Said.plain(Texts.title("menu.node", Texts.titleName("resource", null))));
    }

    @Test void whiteNamesTakeTheDarkColourOfTheTitle() {
        assertEquals(LegacyComponentSerializer.legacySection().serialize(Texts.title("menu.node", Texts.titleName("resource", "Iron"))).replace("§r", ""),
                LegacyComponentSerializer.legacySection().serialize(Texts.title("menu.node", Texts.titleName("resource", "§fIron"))).replace("§r", ""));
    }
}
