package ortero.survivalcreativity.com.client.gui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.prefab.Prefab;
import ortero.survivalcreativity.com.client.prefab.PrefabSession;
import ortero.survivalcreativity.com.client.prefab.PrefabStorage;
import ortero.survivalcreativity.com.client.render.PrefabThumbnails;

/**
 * The player's prefabs. In {@link Mode#MANAGE} each row can be edited or deleted and new
 * prefabs are started from here; in {@link Mode#PICK} clicking a row chooses it as the
 * starting point for a new prefab.
 */
public class PrefabListScreen extends Screen {
	public enum Mode {
		MANAGE,
		PICK
	}

	private static final int LIST_START_Y = 48;
	private static final int PANEL_HEIGHT = 44;
	private static final int ROW_GAP = 4;
	private static final int ROW_HEIGHT = PANEL_HEIGHT + ROW_GAP;
	private static final int THUMBNAIL_SIZE = 40;
	private static final int SCROLL_COLUMN = 20 + ROW_GAP;
	private static final int BLOCKS_WIDTH = 50;
	private static final int EDIT_WIDTH = 45;
	private static final int DELETE_WIDTH = 55;
	private static final int INFO_MAX_WIDTH = 230;
	private static final int INFO_MIN_WIDTH = 110;
	private static final int PICK_ROW_WIDTH = 300;
	private static final int BOTTOM_AREA = 36;

	private final Mode mode;
	private final @Nullable Screen parent;
	private final @Nullable Consumer<Prefab> onPick;
	private List<Prefab> prefabs;
	private int scroll;
	private int visibleRows;
	private int rowLeft;
	private int infoX;
	private int infoWidth;

	private PrefabListScreen(Mode mode, @Nullable Screen parent, @Nullable Consumer<Prefab> onPick) {
		super(Component.translatable(mode == Mode.PICK
			? "screen.survivalcreativitymod.prefab_pick_title"
			: "screen.survivalcreativitymod.prefab_list_title"));
		this.mode = mode;
		this.parent = parent;
		this.onPick = onPick;
		this.prefabs = new ArrayList<>(PrefabStorage.loadAll(Minecraft.getInstance()));
	}

	public static PrefabListScreen manage(@Nullable Screen parent) {
		return new PrefabListScreen(Mode.MANAGE, parent, null);
	}

	public static PrefabListScreen pick(Screen parent, Consumer<Prefab> onPick) {
		return new PrefabListScreen(Mode.PICK, parent, onPick);
	}

	@Override
	protected void init() {
		clearWidgets();
		visibleRows = Math.max(1, (height - BOTTOM_AREA - LIST_START_Y) / ROW_HEIGHT);
		scroll = Math.clamp(scroll, 0, Math.max(0, prefabs.size() - visibleRows));

		if (mode == Mode.MANAGE) {
			int buttonsWidth = BLOCKS_WIDTH + EDIT_WIDTH + DELETE_WIDTH + 3 * ROW_GAP;
			infoWidth = Math.clamp(width - 16 - SCROLL_COLUMN - buttonsWidth, INFO_MIN_WIDTH, INFO_MAX_WIDTH);
			int rowWidth = SCROLL_COLUMN + infoWidth + buttonsWidth;
			rowLeft = Math.max(0, (width - rowWidth) / 2);
		} else {
			infoWidth = Math.min(PICK_ROW_WIDTH, width - 16 - SCROLL_COLUMN);
			rowLeft = Math.max(0, (width - SCROLL_COLUMN - infoWidth) / 2);
		}
		infoX = rowLeft + SCROLL_COLUMN;

		int end = Math.min(prefabs.size(), scroll + visibleRows);
		for (int i = scroll; i < end; i++) {
			Prefab prefab = prefabs.get(i);
			int y = LIST_START_Y + (i - scroll) * ROW_HEIGHT;
			if (mode == Mode.PICK) {
				addRenderableWidget(new PrefabButton(infoX, y, infoWidth, prefab));
				continue;
			}
			y += (PANEL_HEIGHT - 20) / 2;
			int blocksX = infoX + infoWidth + ROW_GAP;
			int editX = blocksX + BLOCKS_WIDTH + ROW_GAP;
			int deleteX = editX + EDIT_WIDTH + ROW_GAP;
			addRenderableWidget(Button.builder(Component.translatable("screen.survivalcreativitymod.blocks_btn"),
					b -> minecraft.gui.setScreen(ImaginationBlocksScreen.forPrefab(this, prefab, minecraft.level)))
				.bounds(blocksX, y, BLOCKS_WIDTH, 20)
				.build());
			addRenderableWidget(Button.builder(Component.translatable("screen.survivalcreativitymod.edit"),
					b -> PrefabSession.INSTANCE.startEdit(minecraft, prefab))
				.bounds(editX, y, EDIT_WIDTH, 20)
				.build());
			addRenderableWidget(Button.builder(Component.translatable("screen.survivalcreativitymod.delete"),
					b -> confirmDelete(prefab))
				.bounds(deleteX, y, DELETE_WIDTH, 20)
				.build());
		}

		if (prefabs.size() > visibleRows) {
			addRenderableWidget(Button.builder(Component.literal("▲"), b -> scrollBy(-1))
				.bounds(rowLeft, LIST_START_Y, 20, 20)
				.build()).active = scroll > 0;
			addRenderableWidget(Button.builder(Component.literal("▼"), b -> scrollBy(1))
				.bounds(rowLeft, LIST_START_Y + 24, 20, 20)
				.build()).active = scroll < prefabs.size() - visibleRows;
		}

		int bottomY = height - 28;
		if (mode == Mode.MANAGE) {
			addRenderableWidget(Button.builder(Component.translatable("screen.survivalcreativitymod.prefab_new"),
					b -> minecraft.gui.setScreen(new NewPrefabScreen(this)))
				.bounds(width / 2 - 154, bottomY, 100, 20)
				.build());
			addRenderableWidget(Button.builder(Component.translatable("screen.survivalcreativitymod.prefab_holograms"),
					b -> backToHolograms())
				.bounds(width / 2 - 50, bottomY, 100, 20)
				.build());
			addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> minecraft.gui.setScreen(null))
				.bounds(width / 2 + 54, bottomY, 100, 20)
				.build());
		} else {
			addRenderableWidget(Button.builder(Component.translatable("gui.back"), b -> onClose())
				.bounds(width / 2 - 50, bottomY, 100, 20)
				.build());
		}
	}

	private void scrollBy(int delta) {
		int max = Math.max(0, prefabs.size() - visibleRows);
		int next = Math.clamp(scroll + delta, 0, max);
		if (next != scroll) {
			scroll = next;
			rebuildWidgets();
		}
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (scrollY != 0 && prefabs.size() > visibleRows) {
			scrollBy(scrollY > 0 ? -1 : 1);
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	private void choose(Prefab prefab) {
		if (onPick != null) {
			onPick.accept(prefab);
		}
	}

	private void confirmDelete(Prefab prefab) {
		minecraft.gui.setScreen(new PrefabConfirmScreen(
			Component.translatable("screen.survivalcreativitymod.prefab_delete_title", prefab.name()),
			Component.translatable("screen.survivalcreativitymod.prefab_delete_hint"),
			Component.translatable("screen.survivalcreativitymod.delete"),
			Component.translatable("gui.cancel"),
			true,
			() -> {
				try {
					PrefabStorage.delete(minecraft, prefab.id());
					prefabs.removeIf(entry -> entry.id().equals(prefab.id()));
					if (minecraft.player != null) {
						minecraft.player.sendOverlayMessage(
							Component.translatable("message.survivalcreativitymod.prefab_deleted", prefab.name()));
					}
				} catch (IOException e) {
					SurvivalCreativityMod.LOGGER.error("Failed to delete prefab \"{}\"", prefab.name(), e);
					if (minecraft.player != null) {
						minecraft.player.sendOverlayMessage(
							Component.translatable("message.survivalcreativitymod.prefab_delete_failed"));
					}
				}
				minecraft.gui.setScreen(this);
			},
			() -> minecraft.gui.setScreen(this)
		));
	}

	private void backToHolograms() {
		minecraft.gui.setScreen(null);
		ImaginationManager.INSTANCE.openMenu(minecraft);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		ScreenClip.run(graphics, width, height, () -> super.extractRenderState(graphics));
		graphics.centeredText(font, title, width / 2, 8, 0xFFFFFFFF);
		graphics.centeredText(font, Component.translatable(mode == Mode.PICK
				? "screen.survivalcreativitymod.prefab_pick_hint"
				: "screen.survivalcreativitymod.prefab_list_hint"),
			width / 2, 22, 0xFFA0A0A0);
		if (prefabs.size() > visibleRows) {
			graphics.centeredText(font, Component.translatable("screen.survivalcreativitymod.prefab_list_range",
					scroll + 1, Math.min(prefabs.size(), scroll + visibleRows), prefabs.size()),
				width / 2, 34, 0xFF808080);
		}

		if (prefabs.isEmpty()) {
			graphics.centeredText(font, Component.translatable("screen.survivalcreativitymod.prefab_list_empty"),
				width / 2, LIST_START_Y + 30, 0xFFA0A0A0);
			return;
		}
		if (mode == Mode.MANAGE) {
			int end = Math.min(prefabs.size(), scroll + visibleRows);
			for (int i = scroll; i < end; i++) {
				extractRowInfo(graphics, prefabs.get(i), LIST_START_Y + (i - scroll) * ROW_HEIGHT);
			}
		}
	}

	private void extractRowInfo(GuiGraphicsExtractor graphics, Prefab prefab, int y) {
		graphics.fill(infoX, y, infoX + infoWidth, y + PANEL_HEIGHT, 0x66000000);
		graphics.outline(infoX, y, infoWidth, PANEL_HEIGHT, 0x33FFFFFF);
		extractPrefab(graphics, prefab, infoX, y, infoWidth, 0xFF9AB0C0);
	}

	/** Picture on the left; name, block count and size beside it. */
	private static void extractPrefab(GuiGraphicsExtractor graphics, Prefab prefab, int x, int y, int width, int detailsColor) {
		int inset = (PANEL_HEIGHT - THUMBNAIL_SIZE) / 2;
		PrefabThumbnails.extract(graphics, prefab, x + inset, y + inset, THUMBNAIL_SIZE);

		Font font = Minecraft.getInstance().font;
		int textX = x + PANEL_HEIGHT + 4;
		int room = x + width - 6 - textX;
		String name = prefab.name();
		if (font.width(name) > room) {
			name = font.plainSubstrByWidth(name, Math.max(0, room - font.width("…"))) + "…";
		}
		int[] size = prefab.size();
		graphics.text(font, name, textX, y + 7, 0xFFFFFFFF);
		graphics.text(font, Component.translatable(
			prefab.blockCount() == 1
				? "screen.survivalcreativitymod.prefab_row_block"
				: "screen.survivalcreativitymod.prefab_row_blocks",
			prefab.blockCount()), textX, y + 19, detailsColor);
		graphics.text(font, Component.translatable("screen.survivalcreativitymod.prefab_row_size", size[0], size[1], size[2]),
			textX, y + 30, detailsColor);
	}

	/** A whole row as one button, for picking a prefab. */
	private final class PrefabButton extends Button {
		private final Prefab prefab;

		private PrefabButton(int x, int y, int width, Prefab prefab) {
			super(x, y, width, PANEL_HEIGHT, Component.literal(prefab.name()), b -> choose(prefab), DEFAULT_NARRATION);
			this.prefab = prefab;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor graphics) {
			extractDefaultSprite(graphics);
			extractPrefab(graphics, prefab, getX(), getY(), getWidth(), 0xFFD0D8E0);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
