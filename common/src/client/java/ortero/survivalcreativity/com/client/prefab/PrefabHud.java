package ortero.survivalcreativity.com.client.prefab;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import ortero.survivalcreativity.com.client.ModKeys;

/**
 * Instructions pinned to the left edge of the screen while building or placing a prefab.
 * Key names follow the player's own bindings.
 */
public final class PrefabHud {
	private static final int MARGIN = 6;
	private static final int PADDING = 6;
	private static final int LINE_HEIGHT = 11;
	private static final int PANEL_COLOR = 0x90000000;
	private static final int ACCENT_COLOR = 0xFF5BE37D;
	private static final int TITLE_COLOR = 0xFF5BE37D;
	private static final int SUBTITLE_COLOR = 0xFFB0B0B0;
	private static final int TEXT_COLOR = 0xFFFFFFFF;
	private static final int NOTE_COLOR = 0xFF8C8C8C;

	private PrefabHud() {
	}

	private record Line(Component text, int color, int gapBefore) {
	}

	public static void extract(GuiGraphicsExtractor graphics) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.gui.hud.isHidden()) {
			return;
		}
		if (BuildPickSession.INSTANCE.isActive()) {
			extractPanel(graphics, client.font, pickingLines(client, BuildPickSession.INSTANCE), true);
		} else if (PrefabSession.INSTANCE.isActive()) {
			extractPanel(graphics, client.font, buildingLines(PrefabSession.INSTANCE), true);
		} else if (PrefabPlacement.INSTANCE.prefab() != null) {
			PrefabPlacement placement = PrefabPlacement.INSTANCE;
			extractPanel(graphics, client.font,
				placement.isPlaced() ? placedLines(client, placement.prefab()) : placingLines(client, placement, placement.prefab()), false);
		}
	}

	private static List<Line> placingLines(Minecraft client, PrefabPlacement placement, Prefab prefab) {
		List<Line> lines = new ArrayList<>();
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.placing_title"), TITLE_COLOR, 0));
		lines.add(new Line(Component.literal(prefab.name()), SUBTITLE_COLOR, 0));
		Component sneak = client.options.keyShift.getTranslatedKeyMessage();
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.placing_turn"), TEXT_COLOR, 5));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.placing_height", sneak), TEXT_COLOR, 0));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.placing_distance", Component.translatable("hud.survivalcreativitymod.placing_control")), TEXT_COLOR, 0));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.placing_set", useKey(client)), TEXT_COLOR, 0));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.placing_cancel", ModKeys.keyName(ModKeys.hidePreview, "U")), TEXT_COLOR, 0));
		int height = placement.height();
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.placing_now",
			height > 0 ? "+" + height : Integer.toString(height), placement.distance()), NOTE_COLOR, 5));
		return lines;
	}

	private static List<Line> pickingLines(Minecraft client, BuildPickSession session) {
		List<Line> lines = new ArrayList<>();
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.pick_title"), TITLE_COLOR, 0));
		int[] size = session.size();
		int placed = (session.corner(0) != null ? 1 : 0) + (session.corner(1) != null ? 1 : 0);
		lines.add(new Line(size != null
			? Component.translatable("hud.survivalcreativitymod.pick_size", size[0], size[1], size[2])
			: Component.translatable("hud.survivalcreativitymod.pick_corners", placed), size != null ? TITLE_COLOR : SUBTITLE_COLOR, 0));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.pick_place", useKey(client)), TEXT_COLOR, 5));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.pick_take", attackKey(client)), TEXT_COLOR, 0));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.pick_save", ModKeys.keyName(ModKeys.save, "K")), TEXT_COLOR, 0));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.pick_back", ModKeys.keyName(ModKeys.hidePreview, "U")), TEXT_COLOR, 0));
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.pick_note"), NOTE_COLOR, 5));
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.pick_note2"), NOTE_COLOR, 0));
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.pick_note_air"), NOTE_COLOR, 0));
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.pick_note_air2"), NOTE_COLOR, 0));
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.pick_note3"), NOTE_COLOR, 0));
		return lines;
	}

	/** The game calls the left mouse button "Left Button". */
	private static Component attackKey(Minecraft client) {
		return client.options.keyAttack.saveString().equals("key.mouse.left")
			? Component.translatable("hud.survivalcreativitymod.left_click")
			: client.options.keyAttack.getTranslatedKeyMessage();
	}

	private static List<Line> placedLines(Minecraft client, Prefab prefab) {
		List<Line> lines = new ArrayList<>();
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.placed_title"), TITLE_COLOR, 0));
		lines.add(new Line(Component.literal(prefab.name()), SUBTITLE_COLOR, 0));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.placed_move", useKey(client)), TEXT_COLOR, 5));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.placed_save", ModKeys.keyName(ModKeys.save, "K")), TEXT_COLOR, 0));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.placed_remove", ModKeys.keyName(ModKeys.hidePreview, "U")), TEXT_COLOR, 0));
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.placed_note"), NOTE_COLOR, 5));
		return lines;
	}

	/** The game calls the right mouse button "Right Button". */
	private static Component useKey(Minecraft client) {
		return client.options.keyUse.saveString().equals("key.mouse.right")
			? Component.translatable("hud.survivalcreativitymod.placing_right_click")
			: client.options.keyUse.getTranslatedKeyMessage();
	}

	private static List<Line> buildingLines(PrefabSession session) {
		List<Line> lines = new ArrayList<>();
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.prefab_title"), TITLE_COLOR, 0));
		Prefab source = session.source();
		Component subtitle = switch (session.kind()) {
			case NEW -> Component.translatable("hud.survivalcreativitymod.prefab_new");
			case EDIT -> Component.translatable("hud.survivalcreativitymod.prefab_editing", source != null ? source.name() : "");
			case COPY -> Component.translatable("hud.survivalcreativitymod.prefab_copying", source != null ? source.name() : "");
			case HOLOGRAM -> Component.translatable("hud.survivalcreativitymod.prefab_from_hologram", source != null ? source.name() : "");
		};
		lines.add(new Line(subtitle, SUBTITLE_COLOR, 0));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.prefab_key_bedrock", ModKeys.keyName(ModKeys.summonBedrock, "B")), TEXT_COLOR, 5));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.prefab_key_save", ModKeys.keyName(ModKeys.save, "K")), TEXT_COLOR, 0));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.prefab_key_discard", ModKeys.keyName(ModKeys.hidePreview, "U")), TEXT_COLOR, 0));
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.prefab_note_anchor"), NOTE_COLOR, 5));
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.prefab_note_anchor2"), NOTE_COLOR, 0));
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.prefab_note_anchor3",
			Minecraft.getInstance().options.keyShift.getTranslatedKeyMessage(), useKey(Minecraft.getInstance())), NOTE_COLOR, 0));
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.prefab_note_bedrock"), NOTE_COLOR, 0));
		return lines;
	}

	/** Not centred: in the corner, out of the way of lining something up. */
	private static void extractPanel(GuiGraphicsExtractor graphics, Font font, List<Line> lines, boolean centred) {
		int textWidth = 0;
		int textHeight = 0;
		for (Line line : lines) {
			textWidth = Math.max(textWidth, font.width(line.text()));
			textHeight += line.gapBefore() + LINE_HEIGHT;
		}
		int panelWidth = textWidth + PADDING * 2 + 2;
		int panelHeight = textHeight + PADDING * 2 - 2;
		int x = MARGIN;
		int y = centred ? Math.max(MARGIN, (graphics.guiHeight() - panelHeight) / 2 - 10) : MARGIN;

		graphics.fill(x, y, x + panelWidth, y + panelHeight, PANEL_COLOR);
		graphics.fill(x, y, x + 2, y + panelHeight, ACCENT_COLOR);

		int textX = x + PADDING + 2;
		int textY = y + PADDING;
		for (Line line : lines) {
			textY += line.gapBefore();
			graphics.text(font, line.text(), textX, textY, line.color());
			textY += LINE_HEIGHT;
		}
	}

	/** "Press [K] to save prefab" with the key highlighted. */
	private static Component keyLine(String key, Component keyName) {
		return Component.translatable(key, keyName.copy().withStyle(ChatFormatting.YELLOW));
	}
}
