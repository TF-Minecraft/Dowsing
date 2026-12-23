package net.tfminecraft.dowsing.testsupport;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.tfminecraft.tlibs.feedback.SentMessages;
import org.bukkit.command.CommandSender;
import org.bukkit.inventory.ItemStack;

/** What the plugin said during the running test, and the visible text of its menus. */
public final class Said {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{[a-z-]+}");
    static SentMessages sent;
    private Said() {}

    /** Every message this one got, oldest first, without colours. */
    public static List<String> to(CommandSender player) {
        return sent.all().stream().filter(one -> one.to().equals(player)).map(one -> one.message().plain()).toList();
    }
    public static void said(CommandSender player, String part) {
        assertTrue(to(player).stream().anyMatch(text -> text.contains(part)), () -> part + " not in " + to(player));
    }
    /** Whether a message to this one has a part with exactly this text and colour. */
    public static boolean shows(CommandSender player, Component part) {
        return sent.all().stream().anyMatch(one -> one.to().equals(player) && has(one.message().component(), part));
    }
    private static boolean has(Component text, Component part) {
        return text.equals(part) || text.children().stream().anyMatch(child -> has(child, part));
    }
    public static void nothing(CommandSender player) { assertEquals(List.of(), to(player)); }
    public static void forget() { sent.clear(); }

    public static String plain(Component text) { return PlainTextComponentSerializer.plainText().serialize(text); }
    public static List<String> plain(List<Component> lines) { return lines.stream().map(Said::plain).toList(); }
    public static List<String> lore(ItemStack item) { return plain(item.getItemMeta().lore()); }
    public static String name(ItemStack item) { return plain(item.getItemMeta().displayName()); }

    static void noOpenPlaceholders() {
        for (var one : sent.all()) assertFalse(PLACEHOLDER.matcher(one.message().plain()).find(), one::toString);
    }
}
