package ortero.survivalcreativity.com.client.gui;

import java.util.Set;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import ortero.survivalcreativity.com.client.prefab.PrefabStorage;

/**
 * Names a new prefab. The name is checked as you type: it can't be blank and can't match
 * another prefab's name (ignoring case and surrounding spaces). Escape goes back to building.
 */
public class SavePrefabScreen extends Screen {
	private static final int BOX_WIDTH = 220;
	private static final int ERROR_COLOR = 0xFFFF5555;
	private static final int HINT_COLOR = 0xFFA0A0A0;

	private final String initialName;
	private final Set<String> takenNameKeys;
	private final Consumer<String> onSave;
	private final Runnable onCancel;
	private EditBox nameBox;
	private Button saveButton;
	private @Nullable Component status;
	private int statusColor = HINT_COLOR;
	private boolean decided;

	public SavePrefabScreen(String initialName, Set<String> takenNameKeys, Consumer<String> onSave, Runnable onCancel) {
		super(Component.translatable("screen.survivalcreativitymod.prefab_save_title"));
		this.initialName = initialName;
		this.takenNameKeys = Set.copyOf(takenNameKeys);
		this.onSave = onSave;
		this.onCancel = onCancel;
	}

	@Override
	protected void init() {
		String current = nameBox != null ? nameBox.getValue() : initialName;
		nameBox = new EditBox(font, width / 2 - BOX_WIDTH / 2, height / 2 - 10, BOX_WIDTH, 20,
			Component.translatable("screen.survivalcreativitymod.prefab_name"));
		nameBox.setMaxLength(PrefabStorage.MAX_NAME_LENGTH);
		nameBox.setHint(Component.translatable("screen.survivalcreativitymod.prefab_name_hint"));
		nameBox.setValue(current);
		nameBox.setResponder(text -> validate());
		addRenderableWidget(nameBox);

		saveButton = Button.builder(Component.translatable("screen.survivalcreativitymod.prefab_save_confirm"), b -> trySave())
			.bounds(width / 2 - BOX_WIDTH / 2, height / 2 + 26, BOX_WIDTH / 2 - 4, 20)
			.build();
		addRenderableWidget(saveButton);
		addRenderableWidget(Button.builder(Component.translatable("screen.survivalcreativitymod.prefab_keep_building"), b -> onClose())
			.bounds(width / 2 + 4, height / 2 + 26, BOX_WIDTH / 2 - 4, 20)
			.build());

		setInitialFocus(nameBox);
		validate();
	}

	/** @return true when the current name can be saved */
	private boolean validate() {
		String name = nameBox.getValue().trim();
		boolean valid;
		if (name.isEmpty()) {
			status = Component.translatable("screen.survivalcreativitymod.prefab_name_empty");
			statusColor = HINT_COLOR;
			valid = false;
		} else if (takenNameKeys.contains(PrefabStorage.nameKey(name))) {
			status = Component.translatable("screen.survivalcreativitymod.prefab_name_taken");
			statusColor = ERROR_COLOR;
			valid = false;
		} else {
			status = null;
			valid = true;
		}
		nameBox.setTextColor(valid || name.isEmpty() ? 0xFFE0E0E0 : ERROR_COLOR);
		saveButton.active = valid;
		return valid;
	}

	private void trySave() {
		if (decided || !validate()) {
			return;
		}
		decided = true;
		onSave.accept(nameBox.getValue().trim());
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isConfirmation() && getFocused() == nameBox) {
			trySave();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		if (decided) {
			return;
		}
		decided = true;
		onCancel.run();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		ScreenClip.run(graphics, width, height, () -> super.extractRenderState(graphics));
		graphics.centeredText(font, title, width / 2, height / 2 - 42, 0xFFFFFFFF);
		graphics.centeredText(font, Component.translatable("screen.survivalcreativitymod.prefab_save_hint"),
			width / 2, height / 2 - 28, HINT_COLOR);
		if (status != null) {
			graphics.centeredText(font, status, width / 2, height / 2 + 14, statusColor);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
