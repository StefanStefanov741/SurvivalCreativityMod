package ortero.survivalcreativity.com.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import ortero.survivalcreativity.com.client.prefab.BuildPickSession;
import ortero.survivalcreativity.com.client.prefab.HologramPrefabs;
import ortero.survivalcreativity.com.client.prefab.PrefabSession;
import ortero.survivalcreativity.com.client.prefab.PrefabStorage;

/** How to start a new prefab: from scratch, from another prefab, from a hologram or from what stands in the world. */
public class NewPrefabScreen extends Screen {
	private static final int BUTTON_WIDTH = 220;

	private final Screen parent;
	private final boolean hasPrefabs;
	private final boolean hasHolograms;

	public NewPrefabScreen(Screen parent) {
		super(Component.translatable("screen.survivalcreativitymod.prefab_new_title"));
		this.parent = parent;
		this.hasPrefabs = !PrefabStorage.loadAll(Minecraft.getInstance()).isEmpty();
		this.hasHolograms = HologramPrefabs.anyUsable(Minecraft.getInstance());
	}

	@Override
	protected void init() {
		int x = width / 2 - BUTTON_WIDTH / 2;
		int y = height / 2 - 40;

		addRenderableWidget(Button.builder(
				Component.translatable("screen.survivalcreativitymod.prefab_from_scratch"),
				b -> PrefabSession.INSTANCE.startNew(minecraft))
			.bounds(x, y, BUTTON_WIDTH, 20)
			.tooltip(Tooltip.create(Component.translatable("screen.survivalcreativitymod.prefab_from_scratch_tooltip")))
			.build());

		Button fromPrefab = Button.builder(
				Component.translatable("screen.survivalcreativitymod.prefab_from_prefab"),
				b -> minecraft.gui.setScreen(PrefabListScreen.pick(this,
					prefab -> PrefabSession.INSTANCE.startCopy(minecraft, prefab))))
			.bounds(x, y + 24, BUTTON_WIDTH, 20)
			.tooltip(Tooltip.create(Component.translatable(hasPrefabs
				? "screen.survivalcreativitymod.prefab_from_prefab_tooltip"
				: "screen.survivalcreativitymod.prefab_from_prefab_none")))
			.build();
		fromPrefab.active = hasPrefabs;
		addRenderableWidget(fromPrefab);

		Button fromHologram = Button.builder(
				Component.translatable("screen.survivalcreativitymod.prefab_from_hologram"),
				b -> minecraft.gui.setScreen(PrefabListScreen.pickHologram(this,
					hologram -> PrefabSession.INSTANCE.startFromHologram(minecraft, hologram))))
			.bounds(x, y + 48, BUTTON_WIDTH, 20)
			.tooltip(Tooltip.create(Component.translatable(hasHolograms
				? "screen.survivalcreativitymod.prefab_from_hologram_tooltip"
				: "screen.survivalcreativitymod.prefab_from_hologram_none")))
			.build();
		fromHologram.active = hasHolograms;
		addRenderableWidget(fromHologram);

		addRenderableWidget(Button.builder(
				Component.translatable("screen.survivalcreativitymod.prefab_from_build"),
				b -> BuildPickSession.INSTANCE.start(minecraft))
			.bounds(x, y + 72, BUTTON_WIDTH, 20)
			.tooltip(Tooltip.create(Component.translatable("screen.survivalcreativitymod.prefab_from_build_tooltip")))
			.build());

		addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
			.bounds(width / 2 - 50, y + 108, 100, 20)
			.build());
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		ScreenClip.run(graphics, width, height, () -> super.extractRenderState(graphics));
		graphics.centeredText(font, title, width / 2, height / 2 - 72, 0xFFFFFFFF);
		graphics.centeredText(font, Component.translatable("screen.survivalcreativitymod.prefab_new_hint"),
			width / 2, height / 2 - 58, 0xFFA0A0A0);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
