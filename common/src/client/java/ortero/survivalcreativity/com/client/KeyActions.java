package ortero.survivalcreativity.com.client;

import net.minecraft.client.Minecraft;

import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.prefab.BuildPickSession;
import ortero.survivalcreativity.com.client.prefab.PrefabPlacement;
import ortero.survivalcreativity.com.client.prefab.PrefabSession;

/**
 * What each mod key does right now. Keys are shared between features: in the prefab sky
 * world K saves the prefab and U discards it, while picking a build from the world K saves what
 * is marked and U goes back, and while placing a prefab K keeps it as a hologram and
 * U puts it away; everywhere else they keep their imagination meaning. Both loaders route their key
 * presses through here so behaviour is identical.
 */
public final class KeyActions {
	private KeyActions() {
	}

	public static void toggleEdit(Minecraft client) {
		if (!inPrivateWorld(client)) {
			ImaginationManager.INSTANCE.toggleEdit(client);
		}
	}

	public static void save(Minecraft client) {
		if (BuildPickSession.INSTANCE.isActive()) {
			BuildPickSession.INSTANCE.requestSave(client);
			return;
		}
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
		if (!inPrivateWorld(client)) {
			ImaginationManager.INSTANCE.openMenu(client);
		}
	}

	/** In a private world imagination keys do nothing, but say how to get back. */
	private static boolean inPrivateWorld(Minecraft client) {
		if (BuildPickSession.INSTANCE.isActive()) {
			BuildPickSession.INSTANCE.showBusyHint(client);
			return true;
		}
		if (PrefabSession.INSTANCE.isActive()) {
			PrefabSession.INSTANCE.showBusyHint(client);
			return true;
		}
		return false;
	}

	public static void hidePreview(Minecraft client) {
		if (BuildPickSession.INSTANCE.isActive()) {
			BuildPickSession.INSTANCE.discard(client);
			return;
		}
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
		BuildPickSession.INSTANCE.tick(client);
	}
}
