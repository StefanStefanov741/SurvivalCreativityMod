package ortero.survivalcreativity.com.client.imagination;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Tallies blocks to place (−) and blocks to mine (+) for a hologram, kept separate.
 */
public final class ImaginationMaterials {
	private static final int MAX_MESSAGE_LENGTH = 240;

	private ImaginationMaterials() {
	}

	public record Entry(Component name, int count, boolean placement, ItemStack icon) {
		public String line() {
			String sign = placement ? "-" : "+";
			return sign + count + " " + name.getString();
		}
	}

	public record Summary(List<Entry> toPlace, List<Entry> toBreak, boolean supported) {
		public static Summary unsupported() {
			return new Summary(List.of(), List.of(), false);
		}

		public boolean isEmpty() {
			return toPlace.isEmpty() && toBreak.isEmpty();
		}

		public String asClipboardText(String hologramName) {
			if (!supported) {
				return hologramName + "\n(block list unavailable — older mod version)";
			}
			StringBuilder sb = new StringBuilder();
			sb.append(hologramName).append('\n');
			if (!toPlace.isEmpty()) {
				sb.append("Place:\n");
				for (Entry entry : toPlace) {
					sb.append(entry.line()).append('\n');
				}
			}
			if (!toBreak.isEmpty()) {
				sb.append("Break:\n");
				for (Entry entry : toBreak) {
					sb.append(entry.line()).append('\n');
				}
			}
			return sb.toString().trim();
		}

		public List<String> asChatMessages(String hologramName) {
			String header = "[Imagination] " + hologramName;
			if (!supported) {
				return List.of(header, "(block list unavailable — older mod version)");
			}
			if (isEmpty()) {
				return List.of(header, "(no block changes)");
			}
			List<String> lines = new ArrayList<>();
			toPlace.forEach(entry -> lines.add(entry.line()));
			toBreak.forEach(entry -> lines.add(entry.line()));
			return chatMessages(header, lines, " ");
		}
	}

	/** The header, then as many lines per message as fit. */
	public static List<String> chatMessages(String header, List<String> lines, String separator) {
		List<String> messages = new ArrayList<>();
		messages.add(header);
		StringBuilder current = new StringBuilder();
		for (String line : lines) {
			String part = line.length() > MAX_MESSAGE_LENGTH ? line.substring(0, MAX_MESSAGE_LENGTH) : line;
			if (!current.isEmpty() && current.length() + separator.length() + part.length() > MAX_MESSAGE_LENGTH) {
				messages.add(current.toString());
				current.setLength(0);
			}
			if (!current.isEmpty()) {
				current.append(separator);
			}
			current.append(part);
		}
		if (!current.isEmpty()) {
			messages.add(current.toString());
		}
		return messages;
	}

	public static Summary summarize(Imagination imagination) {
		PlayerMaterials materials = imagination.playerMaterials();
		if (materials == null) {
			return Summary.unsupported();
		}
		Summary summary = materials.toSummary();
		return new Summary(summary.toPlace(), summary.toBreak(), true);
	}
}
