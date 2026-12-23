package net.tfminecraft.dowsing;

import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.tfminecraft.tlibs.feedback.Arg;
import net.tfminecraft.tlibs.feedback.Message;
import net.tfminecraft.tlibs.feedback.MessageType;
import net.tfminecraft.tlibs.feedback.PluginMessages;

/**
 * Every text Dowsing shows, from {@code messages.yml}. The file gives each sent text its type, and with it the colour
 * and the place on screen. Until {@link #load} the copy in the jar is used.
 *
 * <p>Nothing here throws. Money, items and nodes change hands around these calls, and production methods build their
 * menu lore while the configs load: one that failed there would take its node type with it, and nodes that are not
 * loaded lose their files at the next save.
 */
public final class Texts {

	private static final LegacyComponentSerializer NAMES = LegacyComponentSerializer.legacySection();
	private static final Logger LOGGER = Logger.getLogger("Dowsing");
	private static final PluginMessages BUNDLED = PluginMessages.bundled(DowsingMain.class);
	/** News about money, refunds or a lost node or items: a blank text in the server's file does not silence it. */
	private static final Set<String> ALWAYS = Set.of("node.lost", "node.broke", "node.spilled", "node.spilled-one",
			"refund.needed", "refund.pending", "money.pending");
	private static PluginMessages messages = BUNDLED;

	private Texts() {}

	public static void load(Plugin plugin) {
		try {
			messages = PluginMessages.load(plugin);
		} catch (RuntimeException failed) {
			LOGGER.log(Level.SEVERE, "Could not load messages.yml, using the shipped texts", failed);
		}
	}

	/** Reads the server's file again. A file that cannot be read keeps the texts it had. */
	public static void reload() {
		messages.reload();
	}

	/** Everything wrong with the server's file, for staff. */
	public static List<String> problems() {
		return messages.problems();
	}

	/** Sends a text, unless it is empty or only spaces. */
	public static void send(CommandSender to, String key, Arg... args) {
		try {
			Message message = messages.get(key, MessageType.INFO, args);
			if (message.plain().isBlank()) {
				if (!ALWAYS.contains(key)) return;
				message = BUNDLED.get(key, MessageType.INFO, args);
			}
			message.send(to);
		} catch (RuntimeException | LinkageError failed) {
			warn(key, failed);
		}
	}

	/** The text as item lore, or no line at all when it is blank. */
	public static List<Component> lore(String key, Arg... args) {
		return read(key, message -> message.plain().isBlank() ? List.of() : message.itemLines(), List.of(), args);
	}

	/** The text as the name of a button. */
	public static Component item(String key, Arg... args) {
		return read(key, Message::item, Component.empty(), args);
	}

	/** The text for a menu title, in the colours for light backgrounds. */
	public static Component title(String key, Arg... args) {
		return read(key, message -> message.onLightBackground().component(), Component.empty(), args);
	}

	/** The visible characters only, for a text that becomes part of another one. */
	public static String plain(String key, Arg... args) {
		return read(key, Message::plain, "", args);
	}

	/** A text with its colours as the value of a placeholder in another one. */
	public static Arg part(String placeholder, String key, Arg... args) {
		return Arg.component(placeholder, read(key, Message::component, Component.empty(), args));
	}

	/** A button word every plugin shares: back, confirm or cancel. */
	public static Component button(String word) {
		return messages.button(word).item();
	}

	/**
	 * The name of a resource, node type, production method or item as the value of a placeholder. The section colours
	 * it got from its config stay, and anything else in it, such as tags, is shown as it was typed.
	 */
	public static Arg name(String placeholder, String name) {
		return Arg.component(placeholder, NAMES.deserialize(name == null ? "" : name));
	}

	/** {@link #name} in a menu title: white, which is hard to read there, becomes the colour of the title. */
	public static Arg titleName(String placeholder, String name) {
		return name(placeholder, name == null ? "" : name.replace("§f", "§r"));
	}

	private static <T> T read(String key, Function<Message, T> part, T fallback, Arg... args) {
		try {
			return part.apply(messages.get(key, MessageType.INFO, args));
		} catch (RuntimeException failed) {
			warn(key, failed);
			return fallback;
		}
	}

	private static void warn(String key, Throwable failed) {
		LOGGER.log(Level.WARNING, "Could not show message '" + key + "'", failed);
	}
}
