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
 * Instructions pinned to the left edge of the screen while building a prefab.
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
		PrefabSession session = PrefabSession.INSTANCE;
		Minecraft client = Minecraft.getInstance();
		if (!session.isActive() || client.player == null || client.gui.hud.isHidden()) {
			return;
		}
		Font font = client.font;

		List<Line> lines = new ArrayList<>();
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.prefab_title"), TITLE_COLOR, 0));
		Prefab source = session.source();
		Component subtitle = switch (session.kind()) {
			case NEW -> Component.translatable("hud.survivalcreativitymod.prefab_new");
			case EDIT -> Component.translatable("hud.survivalcreativitymod.prefab_editing", source != null ? source.name() : "");
			case COPY -> Component.translatable("hud.survivalcreativitymod.prefab_copying", source != null ? source.name() : "");
		};
		lines.add(new Line(subtitle, SUBTITLE_COLOR, 0));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.prefab_key_bedrock", ModKeys.keyName(ModKeys.summonBedrock, "B")), TEXT_COLOR, 5));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.prefab_key_save", ModKeys.keyName(ModKeys.save, "K")), TEXT_COLOR, 0));
		lines.add(new Line(keyLine("hud.survivalcreativitymod.prefab_key_discard", ModKeys.keyName(ModKeys.hidePreview, "U")), TEXT_COLOR, 0));
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.prefab_note_anchor"), NOTE_COLOR, 5));
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.prefab_note_anchor2"), NOTE_COLOR, 0));
		lines.add(new Line(Component.translatable("hud.survivalcreativitymod.prefab_note_bedrock"), NOTE_COLOR, 0));

		int textWidth = 0;
		int textHeight = 0;
		for (Line line : lines) {
			textWidth = Math.max(textWidth, font.width(line.text()));
			textHeight += line.gapBefore() + LINE_HEIGHT;
		}
		int panelWidth = textWidth + PADDING * 2 + 2;
		int panelHeight = textHeight + PADDING * 2 - 2;
		int x = MARGIN;
		int y = Math.max(MARGIN, (graphics.guiHeight() - panelHeight) / 2 - 10);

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
