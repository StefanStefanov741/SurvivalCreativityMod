package ortero.survivalcreativity.com.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Clips everything a screen draws to the screen itself.
 *
 * Buttons and edit boxes clip their text with a scissor. Vanilla clamps the right/bottom
 * edge of a scissor to the window but not the left/top, and the renderer throws
 * ("Scissor ... is out of bounds") for a scissor that starts off-screen. Nested scissors
 * are intersected with their parent, so an outer full-screen scissor keeps every widget's
 * scissor on-screen even when a small window (or large GUI scale) pushes a widget past
 * the edge.
 */
final class ScreenClip {
	private ScreenClip() {
	}

	static void run(GuiGraphicsExtractor graphics, int width, int height, Runnable draw) {
		graphics.enableScissor(0, 0, width, height);
		try {
			draw.run();
		} finally {
			graphics.disableScissor();
		}
	}
}
