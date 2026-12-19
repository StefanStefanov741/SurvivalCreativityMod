package ortero.survivalcreativity.com.client.gui;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Small yes/no popup for prefab actions (delete, overwrite, discard).
 * Escape counts as "cancel". Destructive confirmations get a red button.
 */
public class PrefabConfirmScreen extends Screen {
	private static final int BUTTON_WIDTH = 120;
	private static final int MESSAGE_WIDTH = 280;

	private final Component message;
	private final Component confirmLabel;
	private final Component cancelLabel;
	private final boolean destructive;
	private final Runnable onConfirm;
	private final Runnable onCancel;
	private List<FormattedCharSequence> messageLines = List.of();
	private boolean decided;

	public PrefabConfirmScreen(
		Component title,
		Component message,
		Component confirmLabel,
		Component cancelLabel,
		boolean destructive,
		Runnable onConfirm,
		Runnable onCancel
	) {
		super(title);
		this.message = message;
		this.confirmLabel = confirmLabel;
		this.cancelLabel = cancelLabel;
		this.destructive = destructive;
		this.onConfirm = onConfirm;
		this.onCancel = onCancel;
	}

	@Override
	protected void init() {
		messageLines = font.split(message, Math.min(MESSAGE_WIDTH, width - 40));
		int y = height / 2 + 4 + Math.max(0, messageLines.size() - 1) * 5;
		Component confirm = destructive
			? confirmLabel.copy().withStyle(ChatFormatting.RED)
			: confirmLabel;
		addRenderableWidget(Button.builder(confirm, b -> decide(onConfirm))
			.bounds(width / 2 - BUTTON_WIDTH - 4, y, BUTTON_WIDTH, 20)
			.build());
		Button cancel = Button.builder(cancelLabel, b -> decide(onCancel))
			.bounds(width / 2 + 4, y, BUTTON_WIDTH, 20)
			.build();
		addRenderableWidget(cancel);
		// The safe choice is focused, so a stray Enter never deletes or discards anything.
		setInitialFocus(cancel);
	}

	private void decide(Runnable action) {
		if (decided) {
			return;
		}
		decided = true;
		action.run();
	}

	@Override
	public void onClose() {
		decide(onCancel);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		ScreenClip.run(graphics, width, height, () -> super.extractRenderState(graphics));
		int top = height / 2 - 30 - Math.max(0, messageLines.size() - 1) * 5;
		graphics.centeredText(font, title, width / 2, top, 0xFFFFFFFF);
		int lineY = top + 16;
		for (FormattedCharSequence line : messageLines) {
			graphics.centeredText(font, line, width / 2, lineY, 0xFFAAAAAA);
			lineY += 10;
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
