package ortero.survivalcreativity.com.client.gui;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.prefab.HologramPrefabs;
import ortero.survivalcreativity.com.client.prefab.Prefab;
import ortero.survivalcreativity.com.client.prefab.PrefabPlacement;
import ortero.survivalcreativity.com.client.prefab.PrefabSession;
import ortero.survivalcreativity.com.client.prefab.PrefabStorage;
import ortero.survivalcreativity.com.client.render.PrefabThumbnails;

/**
 * The player's prefabs. In {@link Mode#MANAGE} clicking one places it in the world, each can be
 * edited or deleted, and new prefabs are started from here. It also opens the folder the prefabs
 * are kept in, to share them, and follows what happens in there. In {@link Mode#PICK} clicking a
 * row (a prefab, or a hologram in the form of one) chooses it as the starting point for a new
 * prefab.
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
	private static final int BOTTOM_BUTTON_WIDTH = 92;
	private static final int FOLDER_CHECK_TICKS = 20;
	private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId();
	private static final int DETAILS_COLOR = 0xFFD0D8E0;

	private final Mode mode;
	private final @Nullable Screen parent;
	private final Consumer<Prefab> onClick;
	private final Component hint;
	private final List<Prefab> prefabs;
	/** What {@link #prefabs} was read from; only in {@link Mode#MANAGE}. */
	private PrefabStorage.@Nullable Folder folder;
	private int ticksSinceFolderCheck;
	private boolean windowWasActive = true;
	private int scroll;
	private int visibleRows;
	private int rowLeft;
	private int infoX;
	private int infoWidth;

	private PrefabListScreen(Mode mode, String name, @Nullable Screen parent, List<Prefab> prefabs, Consumer<Prefab> onClick) {
		super(Component.translatable("screen.survivalcreativitymod." + name + "_title"));
		this.hint = Component.translatable("screen.survivalcreativitymod." + name + "_hint");
		this.mode = mode;
		this.parent = parent;
		this.onClick = onClick;
		this.prefabs = new ArrayList<>(prefabs);
	}

	public static PrefabListScreen manage(@Nullable Screen parent) {
		Minecraft client = Minecraft.getInstance();
		PrefabStorage.Folder folder = PrefabStorage.read(client, null);
		PrefabListScreen screen = new PrefabListScreen(Mode.MANAGE, "prefab_list", parent, folder.prefabs(),
			prefab -> PrefabPlacement.INSTANCE.start(client, prefab));
		screen.folder = folder;
		return screen;
	}

	public static PrefabListScreen pick(Screen parent, Consumer<Prefab> onPick) {
		return new PrefabListScreen(Mode.PICK, "prefab_pick", parent, PrefabStorage.loadAll(Minecraft.getInstance()), onPick);
	}

	/** This world's holograms, to start a prefab from. */
	public static PrefabListScreen pickHologram(Screen parent, Consumer<Prefab> onPick) {
		return new PrefabListScreen(Mode.PICK, "prefab_pick_hologram", parent, HologramPrefabs.loadAll(Minecraft.getInstance()), onPick);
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
			addRenderableWidget(new PrefabButton(infoX, y, infoWidth, prefab));
			if (mode == Mode.PICK) {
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
			int buttonX = width / 2 - 154;
			addRenderableWidget(IconButton.withoutLabel(buttonX, bottomY, 20, IconButton.FOLDER,
				Component.translatable("screen.survivalcreativitymod.prefab_folder"),
				Component.translatable("screen.survivalcreativitymod.prefab_folder_tooltip"),
				b -> openFolder()));
			buttonX += 24;
			addRenderableWidget(Button.builder(Component.translatable("screen.survivalcreativitymod.prefab_new"),
					b -> minecraft.gui.setScreen(new NewPrefabScreen(this)))
				.bounds(buttonX, bottomY, BOTTOM_BUTTON_WIDTH, 20)
				.build());
			buttonX += BOTTOM_BUTTON_WIDTH + 4;
			addRenderableWidget(Button.builder(Component.translatable("screen.survivalcreativitymod.prefab_holograms"),
					b -> backToHolograms())
				.bounds(buttonX, bottomY, BOTTOM_BUTTON_WIDTH, 20)
				.build());
			buttonX += BOTTOM_BUTTON_WIDTH + 4;
			addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> minecraft.gui.setScreen(null))
				.bounds(buttonX, bottomY, BOTTOM_BUTTON_WIDTH, 20)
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

	// —— The folder ——

	private void openFolder() {
		try {
			PrefabStorage.openFolder(minecraft);
		} catch (IOException e) {
			SurvivalCreativityMod.LOGGER.error("Failed to open the prefabs folder", e);
			toast(Component.translatable("screen.survivalcreativitymod.prefab_folder_failed"), null);
		}
	}

	/** Shows what was done in the folder: at once when coming back from it, or within a second. */
	@Override
	public void tick() {
		super.tick();
		boolean windowActive = minecraft.isWindowActive();
		boolean cameBack = windowActive && !windowWasActive;
		windowWasActive = windowActive;
		if (folder != null && (cameBack || ++ticksSinceFolderCheck >= FOLDER_CHECK_TICKS)) {
			ticksSinceFolderCheck = 0;
			if (PrefabStorage.hasChanged(minecraft, folder)) {
				reload();
			}
		}
	}

	/** Files that are new come first, where they are seen, until the list is opened again. */
	private void reload() {
		Map<Path, Integer> order = new HashMap<>();
		prefabs.forEach(prefab -> order.put(prefab.file(), order.size()));
		folder = PrefabStorage.read(minecraft, folder);
		List<Prefab> added = new ArrayList<>();
		List<Prefab> others = new ArrayList<>();
		for (Prefab prefab : folder.prefabs()) {
			(order.containsKey(prefab.file()) ? others : added).add(prefab);
		}
		others.sort(Comparator.comparing(prefab -> order.get(prefab.file())));
		prefabs.clear();
		prefabs.addAll(added);
		prefabs.addAll(others);
		if (!added.isEmpty()) {
			scroll = 0;
		}
		rebuildWidgets();
	}

	/** Prefab files dragged onto the window are added to the folder. */
	@Override
	public void onFilesDrop(List<Path> files) {
		if (folder == null) {
			return;
		}
		List<String> failed = new ArrayList<>();
		for (Path file : files) {
			try {
				PrefabStorage.add(minecraft, file);
			} catch (IOException e) {
				SurvivalCreativityMod.LOGGER.error("Failed to add prefab {}", file, e);
				failed.add(String.valueOf(file.getFileName()));
			}
		}
		if (!failed.isEmpty()) {
			toast(Component.translatable("screen.survivalcreativitymod.prefab_add_failed"), Component.literal(String.join(", ", failed)));
		}
		reload();
	}

	private void toast(Component title, @Nullable Component message) {
		SystemToast.addOrUpdate(minecraft.gui.toastManager(), TOAST, title, message);
	}

	/** Which part of the list is shown, and whether the folder has files that can't be read. */
	private Component status() {
		MutableComponent status = Component.empty();
		if (prefabs.size() > visibleRows) {
			status.append(Component.translatable("screen.survivalcreativitymod.prefab_list_range",
				scroll + 1, Math.min(prefabs.size(), scroll + visibleRows), prefabs.size()));
		}
		List<String> unreadable = folder == null ? List.of() : folder.unreadable();
		if (!unreadable.isEmpty()) {
			if (prefabs.size() > visibleRows) {
				status.append("  ");
			}
			status.append((unreadable.size() == 1
				? Component.translatable("screen.survivalcreativitymod.prefab_list_unreadable", shorten(font, unreadable.getFirst(), 120))
				: Component.translatable("screen.survivalcreativitymod.prefab_list_unreadable_many", unreadable.size()))
				.withColor(0xFFFFB060));
		}
		return status;
	}

	private static String shorten(Font font, String text, int room) {
		return font.width(text) <= room ? text : font.plainSubstrByWidth(text, Math.max(0, room - font.width("…"))) + "…";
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
					PrefabStorage.delete(prefab);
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
		graphics.centeredText(font, hint, width / 2, 22, 0xFFA0A0A0);
		graphics.centeredText(font, status(), width / 2, 34, 0xFF808080);

		if (prefabs.isEmpty()) {
			graphics.centeredText(font, Component.translatable("screen.survivalcreativitymod.prefab_list_empty"),
				width / 2, LIST_START_Y + 30, 0xFFA0A0A0);
		}
	}

	/** Picture on the left; name, block count and size beside it. */
	private static void extractPrefab(GuiGraphicsExtractor graphics, Prefab prefab, int x, int y, int width) {
		int inset = (PANEL_HEIGHT - THUMBNAIL_SIZE) / 2;
		PrefabThumbnails.extract(graphics, prefab, x + inset, y + inset, THUMBNAIL_SIZE);

		Font font = Minecraft.getInstance().font;
		int textX = x + PANEL_HEIGHT + 4;
		int room = x + width - 6 - textX;
		int[] size = prefab.size();
		graphics.text(font, shorten(font, prefab.name(), room), textX, y + 7, 0xFFFFFFFF);
		graphics.text(font, Component.translatable(
			prefab.blockCount() == 1
				? "screen.survivalcreativitymod.prefab_row_block"
				: "screen.survivalcreativitymod.prefab_row_blocks",
			prefab.blockCount()), textX, y + 19, DETAILS_COLOR);
		graphics.text(font, Component.translatable("screen.survivalcreativitymod.prefab_row_size", size[0], size[1], size[2]),
			textX, y + 30, DETAILS_COLOR);
	}

	/** Picture, name and size as one button. */
	private final class PrefabButton extends Button {
		private final Prefab prefab;

		private PrefabButton(int x, int y, int width, Prefab prefab) {
			super(x, y, width, PANEL_HEIGHT, Component.literal(prefab.name()), b -> onClick.accept(prefab), DEFAULT_NARRATION);
			this.prefab = prefab;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor graphics) {
			extractDefaultSprite(graphics);
			extractPrefab(graphics, prefab, getX(), getY(), getWidth());
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
