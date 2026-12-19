package ortero.survivalcreativity.com.client.gui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.imagination.HologramSettings;
import ortero.survivalcreativity.com.client.imagination.Imagination;
import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.imagination.ImaginationShare;
import ortero.survivalcreativity.com.client.imagination.ImaginationStorage;

public class ImaginationListScreen extends Screen {
	private static final int LIST_START_Y = 44;
	private static final int LEFT = 8;
	private static final int SLICE_FIELD_WIDTH = 48;
	private static final int ARROW_SIZE = 18;
	private static final int TOGGLE_WIDTH = 148;
	private static final int RESET_WIDTH = 80;
	private static final int SLIDER_WIDTH = 180;
	private static final int CONTROL_ROW = 24;
	private static final int PREFABS_WIDTH = 90;
	private static final int SLICE_COLUMN = 40 + ARROW_SIZE + SLICE_FIELD_WIDTH + ARROW_SIZE + 8;
	/** Space below the control rows: gap, three slice rows, gap, Done button area. */
	private static final int BELOW_CONTROL_ROWS = 2 + 3 * 20 + 6 + 28;

	// List row: [scroll arrows] [name] [Blocks] [Edit] [Share] [Delete]
	private static final int ROW_GAP = 4;
	private static final int SCROLL_COLUMN = 20 + ROW_GAP;
	private static final int BLOCKS_WIDTH = 50;
	private static final int EDIT_WIDTH = 45;
	private static final int SHARE_WIDTH = 50;
	private static final int DELETE_WIDTH = 55;
	private static final int ROW_BUTTONS_WIDTH =
		BLOCKS_WIDTH + EDIT_WIDTH + SHARE_WIDTH + DELETE_WIDTH + 4 * ROW_GAP;
	private static final int NAME_MAX_WIDTH = 115;
	private static final int NAME_MIN_WIDTH = 60;

	private final List<Imagination> imaginations;
	private final String worldLabel;
	private int scroll;
	/** Top of the bottom control block; depends on how many rows the controls wrap into. */
	private int controlsTop;
	/** Top of the slice min/max rows. */
	private int sliceTop;

	private final List<EditBox> sliceFields = new ArrayList<>();

	public ImaginationListScreen(List<Imagination> imaginations) {
		super(Component.translatable("screen.survivalcreativitymod.list"));
		this.imaginations = new ArrayList<>(imaginations);
		this.worldLabel = ImaginationStorage.worldLabel(Minecraft.getInstance());
	}

	@Override
	protected void init() {
		clearWidgets();
		sliceFields.clear();

		// Lay the bottom controls out first: on narrow screens they wrap onto more rows,
		// which leaves less room for the list.
		int[][] controlSlots = flowControlSlots();
		int controlRows = 1 + (controlSlots[controlSlots.length - 1][1] / CONTROL_ROW);
		controlsTop = height - (controlRows * CONTROL_ROW + BELOW_CONTROL_ROWS);
		sliceTop = controlsTop + controlRows * CONTROL_ROW + 2;

		int visible = Math.max(1, (controlsTop - LIST_START_Y - 8) / 24);
		int end = Math.min(imaginations.size(), scroll + visible);

		// Shrink the name button so the whole row fits on screen, then centre the row.
		int nameWidth = Math.clamp(width - 2 * LEFT - SCROLL_COLUMN - ROW_BUTTONS_WIDTH, NAME_MIN_WIDTH, NAME_MAX_WIDTH);
		int rowWidth = SCROLL_COLUMN + nameWidth + ROW_BUTTONS_WIDTH;
		int rowLeft = Math.max(0, (width - rowWidth) / 2);
		int nameX = rowLeft + SCROLL_COLUMN;
		int blocksX = nameX + nameWidth + ROW_GAP;
		int editX = blocksX + BLOCKS_WIDTH + ROW_GAP;
		int shareX = editX + EDIT_WIDTH + ROW_GAP;
		int deleteX = shareX + SHARE_WIDTH + ROW_GAP;

		for (int i = scroll; i < end; i++) {
			Imagination imagination = imaginations.get(i);
			int row = i - scroll;
			int y = LIST_START_Y + row * 24;
			String label = imagination.name() + " (" + imagination.changes().size() + ")";

			addRenderableWidget(Button.builder(Component.literal(label), b -> {
				ImaginationManager.INSTANCE.startPreview(minecraft, imagination);
			}).bounds(nameX, y, nameWidth, 20).build());

			addRenderableWidget(Button.builder(Component.translatable("screen.survivalcreativitymod.blocks_btn"), b -> {
				minecraft.gui.setScreen(new ImaginationBlocksScreen(this, imagination));
			}).bounds(blocksX, y, BLOCKS_WIDTH, 20).build());

			addRenderableWidget(Button.builder(Component.translatable("screen.survivalcreativitymod.edit"), b -> {
				ImaginationManager.INSTANCE.enterEdit(minecraft, imagination);
			}).bounds(editX, y, EDIT_WIDTH, 20).build());

			addRenderableWidget(Button.builder(Component.translatable("screen.survivalcreativitymod.share"), b -> {
				ImaginationShare.share(minecraft, imagination);
			}).bounds(shareX, y, SHARE_WIDTH, 20).build());

			addRenderableWidget(Button.builder(Component.translatable("screen.survivalcreativitymod.delete"), b -> {
				try {
					ImaginationStorage.delete(minecraft, imagination.id());
					imaginations.removeIf(entry -> entry.id().equals(imagination.id()));
					scroll = Math.min(scroll, Math.max(0, imaginations.size() - 1));
					rebuildWidgets();
				} catch (IOException e) {
					SurvivalCreativityMod.LOGGER.error("Failed to delete imagination", e);
				}
			}).bounds(deleteX, y, DELETE_WIDTH, 20).build());
		}

		if (imaginations.size() > visible) {
			addRenderableWidget(Button.builder(Component.literal("▲"), b -> {
				scroll = Math.max(0, scroll - 1);
				rebuildWidgets();
			}).bounds(rowLeft, LIST_START_Y, 20, 20).build());

			addRenderableWidget(Button.builder(Component.literal("▼"), b -> {
				scroll = Math.min(Math.max(0, imaginations.size() - visible), scroll + 1);
				rebuildWidgets();
			}).bounds(rowLeft, LIST_START_Y + 24, 20, 20).build());
		}

		addControls(controlSlots);
		addSliceFields();
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose())
			.bounds(width / 2 - 50, height - 28, 100, 20).build());
		addRenderableWidget(new IconButton(
			width - LEFT - PREFABS_WIDTH,
			height - 28,
			PREFABS_WIDTH,
			20,
			IconButton.BLUEPRINT,
			Component.translatable("screen.survivalcreativitymod.prefabs_btn"),
			Component.translatable("screen.survivalcreativitymod.prefabs_btn_tooltip"),
			button -> minecraft.gui.setScreen(PrefabListScreen.manage(this))
		));
	}

	private int toggleWidth() {
		return Math.min(TOGGLE_WIDTH, (width - 2 * LEFT - 4) / 2);
	}

	private int sliderWidth() {
		return Math.min(SLIDER_WIDTH, width - 2 * LEFT);
	}

	/**
	 * Places the two hide toggles, the slice reset button and the opacity slider left to right,
	 * wrapping to a new row when the next one would run past the right edge.
	 * Returns {x, yOffsetFromControlsTop} for each, in that order.
	 */
	private int[][] flowControlSlots() {
		int[] widths = {toggleWidth(), toggleWidth(), RESET_WIDTH, sliderWidth()};
		int[][] slots = new int[widths.length][];
		int x = LEFT;
		int y = 0;
		for (int i = 0; i < widths.length; i++) {
			if (x > LEFT && x + widths[i] > width - LEFT) {
				x = LEFT;
				y += CONTROL_ROW;
			}
			slots[i] = new int[] {x, y};
			x += widths[i] + 4;
		}
		return slots;
	}

	private void addControls(int[][] slots) {
		addRenderableWidget(new IconToggleButton(
			slots[0][0],
			controlsTop + slots[0][1],
			toggleWidth(),
			20,
			new ItemStack(Items.CONCRETE.pick(DyeColor.CYAN)),
			Component.translatable("screen.survivalcreativitymod.toggle_place_blocks"),
			Component.translatable("screen.survivalcreativitymod.hide_placements_tooltip"),
			HologramSettings::hidePlacements,
			b -> HologramSettings.toggleHidePlacements()
		));

		addRenderableWidget(new IconToggleButton(
			slots[1][0],
			controlsTop + slots[1][1],
			toggleWidth(),
			20,
			new ItemStack(Items.IRON_PICKAXE),
			Component.translatable("screen.survivalcreativitymod.toggle_break_blocks"),
			Component.translatable("screen.survivalcreativitymod.hide_breaks_tooltip"),
			HologramSettings::hideBreaks,
			b -> HologramSettings.toggleHideBreaks()
		));

		addRenderableWidget(Button.builder(
			Component.translatable("screen.survivalcreativitymod.slice_clear"),
			b -> resetSliceToCurrentHologram()
		).bounds(slots[2][0], controlsTop + slots[2][1], RESET_WIDTH, 20)
			.tooltip(Tooltip.create(Component.translatable("screen.survivalcreativitymod.slice_clear_tooltip")))
			.build());

		addOpacitySlider(slots[3][0], controlsTop + slots[3][1]);
	}

	private void addSliceFields() {
		int row0 = sliceTop;
		addSliceField('x', HologramSettings::sliceMinX, HologramSettings::setSliceMinX, LEFT, row0);
		addSliceField('x', HologramSettings::sliceMaxX, HologramSettings::setSliceMaxX, LEFT + SLICE_COLUMN, row0);

		addSliceField('y', HologramSettings::sliceMinY, HologramSettings::setSliceMinY, LEFT, row0 + 20);
		addSliceField('y', HologramSettings::sliceMaxY, HologramSettings::setSliceMaxY, LEFT + SLICE_COLUMN, row0 + 20);

		addSliceField('z', HologramSettings::sliceMinZ, HologramSettings::setSliceMinZ, LEFT, row0 + 40);
		addSliceField('z', HologramSettings::sliceMaxZ, HologramSettings::setSliceMaxZ, LEFT + SLICE_COLUMN, row0 + 40);
	}

	private void resetSliceToCurrentHologram() {
		Imagination preview = ImaginationManager.INSTANCE.preview();
		if (preview != null) {
			HologramSettings.applySliceFromImagination(preview);
		} else {
			HologramSettings.clearSlice();
		}
		syncSliceFieldsFromSettings();
	}

	private void syncSliceFieldsFromSettings() {
		Integer[] values = {
			HologramSettings.sliceMinX(),
			HologramSettings.sliceMaxX(),
			HologramSettings.sliceMinY(),
			HologramSettings.sliceMaxY(),
			HologramSettings.sliceMinZ(),
			HologramSettings.sliceMaxZ()
		};
		for (int i = 0; i < sliceFields.size() && i < values.length; i++) {
			EditBox box = sliceFields.get(i);
			Integer value = values[i];
			box.setValue(value != null ? Integer.toString(value) : "");
		}
	}

	private void addSliceField(
		char axis,
		Supplier<@Nullable Integer> getter,
		Consumer<@Nullable Integer> setter,
		int x,
		int y
	) {
		EditBox box = new EditBox(font, x + 40 + ARROW_SIZE, y, SLICE_FIELD_WIDTH, 18,
			Component.literal("slice-" + axis));
		box.setMaxLength(8);
		Integer current = getter.get();
		if (current != null) {
			box.setValue(Integer.toString(current));
		}
		box.setResponder(text -> {
			if (text == null || text.isEmpty() || "-".equals(text)) {
				setter.accept(null);
				return;
			}
			try {
				setter.accept(Integer.parseInt(text));
			} catch (NumberFormatException ignored) {
				// Keep last valid bound while the player is mid-edit.
			}
		});
		sliceFields.add(box);
		addRenderableWidget(box);

		addRenderableWidget(Button.builder(Component.literal("▼"), b -> {
			int next = HologramSettings.nudgeSliceBound(getter.get(), -1, axis);
			setter.accept(next);
			box.setValue(Integer.toString(next));
		}).bounds(x + 40, y, ARROW_SIZE, 18).build());

		addRenderableWidget(Button.builder(Component.literal("▲"), b -> {
			int next = HologramSettings.nudgeSliceBound(getter.get(), 1, axis);
			setter.accept(next);
			box.setValue(Integer.toString(next));
		}).bounds(x + 40 + ARROW_SIZE + SLICE_FIELD_WIDTH, y, ARROW_SIZE, 18).build());
	}

	private void addOpacitySlider(int x, int y) {
		double sliderValue = (HologramSettings.opacityPercent() - HologramSettings.MIN_OPACITY_PERCENT)
			/ (double) (HologramSettings.MAX_OPACITY_PERCENT - HologramSettings.MIN_OPACITY_PERCENT);
		addRenderableWidget(new AbstractSliderButton(
			x,
			y,
			sliderWidth(),
			20,
			opacityMessage(),
			sliderValue
		) {
			@Override
			protected void updateMessage() {
				setMessage(opacityMessage());
			}

			@Override
			protected void applyValue() {
				int percent = HologramSettings.MIN_OPACITY_PERCENT
					+ (int) Math.round(value * (HologramSettings.MAX_OPACITY_PERCENT - HologramSettings.MIN_OPACITY_PERCENT));
				HologramSettings.setOpacityPercent(Math.clamp(
					percent,
					HologramSettings.MIN_OPACITY_PERCENT,
					HologramSettings.MAX_OPACITY_PERCENT
				));
			}
		});
	}

	private static Component opacityMessage() {
		return Component.translatable(
			"screen.survivalcreativitymod.hologram_opacity",
			HologramSettings.opacityPercent()
		);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		ScreenClip.run(graphics, width, height, () -> super.extractRenderState(graphics));
		graphics.centeredText(font, title, width / 2, 8, 0xFFFFFFFF);
		graphics.centeredText(font, Component.translatable("screen.survivalcreativitymod.list_world", worldLabel),
			width / 2, 20, 0xFFA0A0A0);
		graphics.centeredText(font, Component.translatable("screen.survivalcreativitymod.list_hint"),
			width / 2, 32, 0xFF808080);

		int row0 = sliceTop;
		drawSliceLabel(graphics, "min X", LEFT, row0);
		drawSliceLabel(graphics, "max X", LEFT + SLICE_COLUMN, row0);
		drawSliceLabel(graphics, "min Y", LEFT, row0 + 20);
		drawSliceLabel(graphics, "max Y", LEFT + SLICE_COLUMN, row0 + 20);
		drawSliceLabel(graphics, "min Z", LEFT, row0 + 40);
		drawSliceLabel(graphics, "max Z", LEFT + SLICE_COLUMN, row0 + 40);

		if (imaginations.isEmpty()) {
			graphics.centeredText(font, Component.translatable("screen.survivalcreativitymod.empty_list"),
				width / 2, LIST_START_Y + 40, 0xFFA0A0A0);
		}
	}

	private void drawSliceLabel(GuiGraphicsExtractor graphics, String label, int fieldX, int y) {
		graphics.text(font, label, fieldX, y + 5, 0xFFA0A0A0);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
