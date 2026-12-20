package ortero.survivalcreativity.com.client;

import net.minecraft.client.Minecraft;

import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.prefab.PrefabPlacement;
import ortero.survivalcreativity.com.client.prefab.PrefabSession;

/**
 * What each mod key does right now. Keys are shared between features: in the prefab sky
 * world K saves the prefab and U discards it, and while placing a prefab K keeps it as a hologram and
 * U puts it away; everywhere else they keep their imagination meaning. Both loaders route their key
 * presses through here so behaviour is identical.
 */
public final class KeyActions {
	private KeyActions() {
	}

	public static void toggleEdit(Minecraft client) {
		if (PrefabSession.INSTANCE.isActive()) {
			PrefabSession.INSTANCE.showBusyHint(client);
			return;
		}
		ImaginationManager.INSTANCE.toggleEdit(client);
	}

	public static void save(Minecraft client) {
		if (PrefabSession.INSTANCE.isActive()) {
			PrefabSession.INSTANCE.requestSave(client);
			return;
		}
		if (PrefabPlacement.INSTANCE.isActive()) {
			PrefabPlacement.INSTANCE.requestSave(client);
			return;
		}
		ImaginationManager.INSTANCE.requestSave(client);
	}

	public static void openMenu(Minecraft client) {
		if (PrefabSession.INSTANCE.isActive()) {
			PrefabSession.INSTANCE.showBusyHint(client);
			return;
		}
		ImaginationManager.INSTANCE.openMenu(client);
	}

	public static void hidePreview(Minecraft client) {
		if (PrefabSession.INSTANCE.isActive()) {
			PrefabSession.INSTANCE.requestDiscard(client);
			return;
		}
		if (PrefabPlacement.INSTANCE.isActive()) {
			PrefabPlacement.INSTANCE.cancel(client);
			return;
		}
		ImaginationManager.INSTANCE.clearPreview(client, true);
	}

	public static void summonBedrock(Minecraft client) {
		if (PrefabSession.INSTANCE.isActive()) {
			PrefabSession.INSTANCE.summonBedrock(client);
		}
	}

	/** Per-tick work shared by both loaders, after key handling. */
	public static void tick(Minecraft client) {
		PrefabSession.INSTANCE.tick(client);
		PrefabPlacement.INSTANCE.tick(client);
	}
}
