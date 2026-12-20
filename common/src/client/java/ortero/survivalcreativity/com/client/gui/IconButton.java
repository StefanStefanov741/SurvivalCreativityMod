package ortero.survivalcreativity.com.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import ortero.survivalcreativity.com.SurvivalCreativityMod;

/** Button with a 16×16 picture, alone or before its label, the two centred together. */
public class IconButton extends Button {
	public static final Identifier BLUEPRINT = Identifier.fromNamespaceAndPath(SurvivalCreativityMod.MOD_ID, "icon/blueprint");
	public static final Identifier FOLDER = Identifier.fromNamespaceAndPath(SurvivalCreativityMod.MOD_ID, "icon/folder");
	private static final int ICON_SIZE = 16;
	private static final int ICON_GAP = 4;

	private final Identifier icon;
	private final boolean labelShown;

	public IconButton(int x, int y, int width, int height, Identifier icon, Component label, Component tooltip, OnPress onPress) {
		this(x, y, width, height, icon, label, true, tooltip, onPress);
	}

	private IconButton(
		int x, int y, int width, int height, Identifier icon, Component label, boolean labelShown, Component tooltip, OnPress onPress
	) {
		super(x, y, width, height, label, onPress, DEFAULT_NARRATION);
		this.icon = icon;
		this.labelShown = labelShown;
		setTooltip(Tooltip.create(tooltip));
	}

	/** A square button showing just the picture; the label is only read out by the narrator. */
	public static IconButton withoutLabel(int x, int y, int size, Identifier icon, Component label, Component tooltip, OnPress onPress) {
		return new IconButton(x, y, size, size, icon, label, false, tooltip, onPress);
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor graphics) {
		extractDefaultSprite(graphics);
		int iconY = getY() + (getHeight() - ICON_SIZE) / 2;
		if (!labelShown) {
			graphics.blitSprite(GuiPipeline.TEXTURED, icon, getX() + (getWidth() - ICON_SIZE) / 2, iconY, ICON_SIZE, ICON_SIZE);
			return;
		}
		Font font = Minecraft.getInstance().font;
		int contentWidth = ICON_SIZE + ICON_GAP + font.width(getMessage());
		int x = getX() + Math.max(2, (getWidth() - contentWidth) / 2);
		graphics.blitSprite(GuiPipeline.TEXTURED, icon, x, iconY, ICON_SIZE, ICON_SIZE);
		graphics.text(font, getMessage(), x + ICON_SIZE + ICON_GAP, getY() + (getHeight() - 8) / 2, active ? 0xFFFFFFFF : 0xFFA0A0A0);
	}
}
