package ortero.survivalcreativity.com.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;

import ortero.survivalcreativity.com.client.imagination.HologramSettings;

/** How a hologram looks: in one place, so every way of drawing one agrees. */
final class HologramStyle {
	/** Light that doesn't depend on where a hologram stands. */
	static final int FULL_BRIGHT = 0xF000F0;
	/** A hologram's blocks are this much smaller than real ones, in the middle of their block. */
	static final float GHOST_SCALE = 0.96f;
	static final float GHOST_INSET = (1.0f - GHOST_SCALE) / 2.0f;
	static final float GHOST_LINE_WIDTH = 1.5f;
	static final float BREAK_LINE_WIDTH = 2.5f;
	/** Still fluid is drawn as high as the game draws a source block. */
	static final float MIN_FLUID_HEIGHT = 0.8888889f;

	private static final int GHOST_RGB = 0x60C8FF;
	private static final int BREAK_RGB = 0xFF5555;
	/** The red wash of a block to break never gets so strong that it can't be seen through. */
	private static final int MAX_WASH_ALPHA = 120;

	private HologramStyle() {
	}

	/** The game's "Improved Transparency" can't draw the usual lines, and crashes if asked to. */
	static RenderType lines() {
		return Minecraft.getInstance().gameRenderer.useImprovedTransparency()
			? RenderTypes.linesTranslucentNoDepthWrite()
			: RenderTypes.linesTranslucent();
	}

	/** Multiplied into the colours of a hologram block's model. */
	static int blockTint() {
		return ARGB.color(HologramSettings.opacityByte(), 255, 255, 255);
	}

	static int ghostOutline() {
		return withOpacity(GHOST_RGB);
	}

	static int breakOutline() {
		return withOpacity(BREAK_RGB);
	}

	/** What a block to break is filled with. */
	static int breakWash() {
		return ARGB.color(Math.min(MAX_WASH_ALPHA, HologramSettings.opacityByte()), 255, 64, 64);
	}

	static int withOpacity(int rgb) {
		return ARGB.color(HologramSettings.opacityByte(), rgb & 0xFFFFFF);
	}
}
