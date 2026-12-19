package ortero.survivalcreativity.com.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.ModKeys;

public final class ModKeybindsNeoForge {
	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(SurvivalCreativityMod.id("controls"));

	public static KeyMapping TOGGLE_EDIT;
	public static KeyMapping SAVE;
	public static KeyMapping OPEN_MENU;
	public static KeyMapping HIDE_PREVIEW;
	public static KeyMapping SUMMON_BEDROCK;

	private ModKeybindsNeoForge() {
	}

	public static void register(RegisterKeyMappingsEvent event) {
		TOGGLE_EDIT = new KeyMapping(
			"key.survivalcreativitymod.toggle_edit",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_I,
			CATEGORY
		);
		SAVE = new KeyMapping(
			"key.survivalcreativitymod.save",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_K,
			CATEGORY
		);
		OPEN_MENU = new KeyMapping(
			"key.survivalcreativitymod.open_menu",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_H,
			CATEGORY
		);
		HIDE_PREVIEW = new KeyMapping(
			"key.survivalcreativitymod.hide_preview",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_U,
			CATEGORY
		);
		SUMMON_BEDROCK = new KeyMapping(
			"key.survivalcreativitymod.summon_bedrock",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_B,
			CATEGORY
		);
		event.register(TOGGLE_EDIT);
		event.register(SAVE);
		event.register(OPEN_MENU);
		event.register(HIDE_PREVIEW);
		event.register(SUMMON_BEDROCK);
		ModKeys.bind(TOGGLE_EDIT, SAVE, OPEN_MENU, HIDE_PREVIEW, SUMMON_BEDROCK);
		event.registerCategory(CATEGORY);
	}
}
