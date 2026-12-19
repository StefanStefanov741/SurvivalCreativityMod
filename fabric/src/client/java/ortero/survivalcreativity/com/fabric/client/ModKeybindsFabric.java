package ortero.survivalcreativity.com.fabric.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.ModKeys;

public final class ModKeybindsFabric {
	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(SurvivalCreativityMod.id("controls"));

	public static KeyMapping TOGGLE_EDIT;
	public static KeyMapping SAVE;
	public static KeyMapping OPEN_MENU;
	public static KeyMapping HIDE_PREVIEW;
	public static KeyMapping SUMMON_BEDROCK;

	private ModKeybindsFabric() {
	}

	public static void register() {
		TOGGLE_EDIT = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.survivalcreativitymod.toggle_edit",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_I,
			CATEGORY
		));
		SAVE = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.survivalcreativitymod.save",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_K,
			CATEGORY
		));
		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.survivalcreativitymod.open_menu",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_H,
			CATEGORY
		));
		HIDE_PREVIEW = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.survivalcreativitymod.hide_preview",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_U,
			CATEGORY
		));
		SUMMON_BEDROCK = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.survivalcreativitymod.summon_bedrock",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_B,
			CATEGORY
		));
		ModKeys.bind(TOGGLE_EDIT, SAVE, OPEN_MENU, HIDE_PREVIEW, SUMMON_BEDROCK);
	}
}
