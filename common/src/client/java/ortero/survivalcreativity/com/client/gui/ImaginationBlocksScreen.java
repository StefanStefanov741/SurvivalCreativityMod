package ortero.survivalcreativity.com.client.gui;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import ortero.survivalcreativity.com.client.imagination.Imagination;
import ortero.survivalcreativity.com.client.imagination.ImaginationMaterials;
import ortero.survivalcreativity.com.client.prefab.Prefab;
import ortero.survivalcreativity.com.client.prefab.PrefabMaterials;

/**
 * Shows place (−) and break (+) material counts for one hologram, or what a prefab is made
 * of, with block icons.
 */
public class ImaginationBlocksScreen extends Screen {
	private static final int ROW_HEIGHT = 18;

	private final Screen parent;
	private final Component hint;
	private final List<Row> rows;
	/** Null when there's no list to share. */
	private final @Nullable String clipboardText;
	private final List<String> chatMessages;
	private int scroll;

	private record Row(String text, int color, ItemStack icon) {
	}

	public ImaginationBlocksScreen(Screen parent, Imagination imagination) {
		this(parent, imagination.name(), ImaginationMaterials.summarize(imagination));
	}

	private ImaginationBlocksScreen(Screen parent, String name, ImaginationMaterials.Summary summary) {
		this(
			parent,
			name,
			Component.translatable(summary.supported()
				? "screen.survivalcreativitymod.blocks_hint"
				: "screen.survivalcreativitymod.blocks_legacy_hint"),
			rows(summary),
			summary.supported() ? summary.asClipboardText(name) : null,
			summary.asChatMessages(name)
		);
	}

	private ImaginationBlocksScreen(
		Screen parent,
		String name,
		Component hint,
		List<Row> rows,
		@Nullable String clipboardText,
		List<String> chatMessages
	) {
		super(Component.translatable("screen.survivalcreativitymod.blocks_title", name));
		this.parent = parent;
		this.hint = hint;
		this.rows = rows;
		this.clipboardText = clipboardText;
		this.chatMessages = chatMessages;
	}

	/** Everything needed to build {@code prefab}. */
	public static ImaginationBlocksScreen forPrefab(Screen parent, Prefab prefab, Level level) {
		List<PrefabMaterials.Entry> materials = PrefabMaterials.of(prefab, level);
		List<String> lines = materials.stream().map(PrefabMaterials.Entry::line).toList();
		return new ImaginationBlocksScreen(
			parent,
			prefab.name(),
			Component.translatable("screen.survivalcreativitymod.prefab_blocks_hint"),
			materials.stream().map(entry -> new Row(entry.line(), 0xFFE0E0E0, entry.icon())).toList(),
			prefab.name() + "\n" + String.join("\n", lines),
			ImaginationMaterials.chatMessages("[Prefab] " + prefab.name(), lines, ", ")
		);
	}

	private static List<Row> rows(ImaginationMaterials.Summary summary) {
		List<Row> rows = new ArrayList<>();
		if (!summary.supported()) {
			rows.add(new Row(
				Component.translatable("screen.survivalcreativitymod.blocks_legacy").getString(),
				0xFFFFAA55,
				ItemStack.EMPTY
			));
			return rows;
		}
		if (!summary.toPlace().isEmpty()) {
			rows.add(new Row(Component.translatable("screen.survivalcreativitymod.blocks_place").getString(), 0xFFFFFFFF, ItemStack.EMPTY));
			for (ImaginationMaterials.Entry entry : summary.toPlace()) {
				rows.add(new Row(entry.line(), 0xFFFFAAAA, entry.icon()));
			}
		}
		if (!summary.toBreak().isEmpty()) {
			if (!rows.isEmpty()) {
				rows.add(new Row("", 0xFFE0E0E0, ItemStack.EMPTY));
			}
			rows.add(new Row(Component.translatable("screen.survivalcreativitymod.blocks_break").getString(), 0xFFFFFFFF, ItemStack.EMPTY));
			for (ImaginationMaterials.Entry entry : summary.toBreak()) {
				rows.add(new Row(entry.line(), 0xFFAAFFAA, entry.icon()));
			}
		}
		if (rows.isEmpty()) {
			rows.add(new Row(Component.translatable("screen.survivalcreativitymod.blocks_empty").getString(), 0xFFA0A0A0, ItemStack.EMPTY));
		}
		return rows;
	}

	@Override
	protected void init() {
		clearWidgets();
		int bottomY = height - 36;

		addRenderableWidget(Button.builder(
			Component.translatable("screen.survivalcreativitymod.blocks_back"),
			b -> onClose()
		).bounds(width / 2 - 160, bottomY, 100, 20).build());

		if (clipboardText != null) {
			addRenderableWidget(Button.builder(
				Component.translatable("screen.survivalcreativitymod.blocks_copy"),
				b -> copyToClipboard()
			).bounds(width / 2 - 50, bottomY, 100, 20).build());

			addRenderableWidget(Button.builder(
				Component.translatable("screen.survivalcreativitymod.blocks_share"),
				b -> shareInChat()
			).bounds(width / 2 + 60, bottomY, 100, 20).build());
		}

		scrollBy(0);
		if (rows.size() > visibleRows()) {
			addRenderableWidget(Button.builder(Component.literal("▲"), b -> scrollBy(-1))
				.bounds(scrollArrowX(), 48, 20, 20).build());
			addRenderableWidget(Button.builder(Component.literal("▼"), b -> scrollBy(1))
				.bounds(scrollArrowX(), 72, 20, 20).build());
		}
	}

	private int visibleRows() {
		return Math.max(1, (height - 90) / ROW_HEIGHT);
	}

	private void scrollBy(int delta) {
		scroll = Math.clamp(scroll + delta, 0, Math.max(0, rows.size() - visibleRows()));
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (scrollY != 0 && rows.size() > visibleRows()) {
			scrollBy(scrollY > 0 ? -1 : 1);
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	/** Right of the list on wide screens, pulled in so it stays clickable on narrow ones. */
	private int scrollArrowX() {
		return Math.min(width / 2 + 180, width - 24);
	}

	private void copyToClipboard() {
		minecraft.keyboardHandler.setClipboard(clipboardText);
		if (minecraft.player != null) {
			minecraft.player.sendOverlayMessage(
				Component.translatable("message.survivalcreativitymod.blocks_copied"));
		}
	}

	private void shareInChat() {
		if (minecraft.getConnection() == null) {
			return;
		}
		for (String message : chatMessages) {
			minecraft.getConnection().sendChat(message);
		}
		if (minecraft.player != null) {
			minecraft.player.sendOverlayMessage(
				Component.translatable("message.survivalcreativitymod.blocks_shared"));
		}
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		ScreenClip.run(graphics, width, height, () -> super.extractRenderState(graphics));
		graphics.centeredText(font, title, width / 2, 12, 0xFFFFFFFF);
		graphics.centeredText(font, hint, width / 2, 28, 0xFFA0A0A0);

		int startY = 48;
		int end = Math.min(rows.size(), scroll + visibleRows());
		int x = width / 2 - 160;
		for (int i = scroll; i < end; i++) {
			Row row = rows.get(i);
			int y = startY + (i - scroll) * ROW_HEIGHT;
			if (!row.icon().isEmpty()) {
				graphics.item(row.icon(), x, y);
				graphics.text(font, row.text(), x + 20, y + 4, row.color());
			} else if (!row.text().isEmpty()) {
				graphics.text(font, row.text(), x, y + 4, row.color());
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
