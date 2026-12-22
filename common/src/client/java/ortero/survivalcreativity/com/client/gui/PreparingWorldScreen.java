package ortero.survivalcreativity.com.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;
import net.minecraft.util.Util;

/** Shown for the moment it takes to open a private world; the real one carries on behind it. */
public class PreparingWorldScreen extends Screen {
	private final Runnable onCancel;

	public PreparingWorldScreen(Component title, Runnable onCancel) {
		super(title);
		this.onCancel = onCancel;
	}

	@Override
	protected void init() {
		addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onCancel.run())
			.bounds(width / 2 - 60, height / 2 + 14, 120, 20)
			.build());
	}

	@Override
	public void onClose() {
		onCancel.run();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		ScreenClip.run(graphics, width, height, () -> super.extractRenderState(graphics));
		graphics.centeredText(font, title, width / 2, height / 2 - 18, 0xFFFFFFFF);
		// Same little "still working" animation the game's own loading screens use.
		String dots = ".".repeat(1 + (int) (Util.getMillis() / 400L % 3L));
		graphics.centeredText(font, dots, width / 2, height / 2 - 6, 0xFFA0A0A0);
		Component reassurance = Sandbox.INSTANCE.reassurance();
		if (reassurance != null) {
			graphics.centeredText(font, reassurance, width / 2, height / 2 + 44, 0xFF80D080);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
