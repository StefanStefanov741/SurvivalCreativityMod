package ortero.survivalcreativity.com.client;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;

/**
 * The mod's key mappings, shared with common code once each loader has registered them,
 * so on-screen hints can name whatever key the player actually bound.
 */
public final class ModKeys {
	public static @Nullable KeyMapping toggleEdit;
	public static @Nullable KeyMapping save;
	public static @Nullable KeyMapping openMenu;
	public static @Nullable KeyMapping hidePreview;
	public static @Nullable KeyMapping summonBedrock;

	private ModKeys() {
	}

	public static void bind(
		KeyMapping toggleEdit,
		KeyMapping save,
		KeyMapping openMenu,
		KeyMapping hidePreview,
		KeyMapping summonBedrock
	) {
		ModKeys.toggleEdit = toggleEdit;
		ModKeys.save = save;
		ModKeys.openMenu = openMenu;
		ModKeys.hidePreview = hidePreview;
		ModKeys.summonBedrock = summonBedrock;
	}

	/** Display name of the key bound to {@code mapping}, e.g. "K"; "Unbound" style text when unset. */
	public static Component keyName(@Nullable KeyMapping mapping, String fallback) {
		if (mapping == null) {
			return Component.literal(fallback);
		}
		return mapping.getTranslatedKeyMessage();
	}
}
