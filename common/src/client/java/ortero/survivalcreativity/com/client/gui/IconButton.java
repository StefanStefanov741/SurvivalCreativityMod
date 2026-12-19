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

/** Button with a 16×16 picture before its label, the two centred together. */
public class IconButton extends Button {
	public static final Identifier BLUEPRINT = Identifier.fromNamespaceAndPath(SurvivalCreativityMod.MOD_ID, "icon/blueprint");
	private static final int ICON_SIZE = 16;
	private static final int ICON_GAP = 4;

	private final Identifier icon;

	public IconButton(int x, int y, int width, int height, Identifier icon, Component label, Component tooltip, OnPress onPress) {
		super(x, y, width, height, label, onPress, DEFAULT_NARRATION);
		this.icon = icon;
		setTooltip(Tooltip.create(tooltip));
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor graphics) {
		extractDefaultSprite(graphics);
		Font font = Minecraft.getInstance().font;
		int contentWidth = ICON_SIZE + ICON_GAP + font.width(getMessage());
		int x = getX() + Math.max(2, (getWidth() - contentWidth) / 2);
		graphics.blitSprite(GuiPipeline.TEXTURED, icon, x, getY() + (getHeight() - ICON_SIZE) / 2, ICON_SIZE, ICON_SIZE);
		graphics.text(font, getMessage(), x + ICON_SIZE + ICON_GAP, getY() + (getHeight() - 8) / 2, active ? 0xFFFFFFFF : 0xFFA0A0A0);
	}
}
