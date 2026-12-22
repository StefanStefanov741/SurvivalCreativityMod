package ortero.survivalcreativity.com.client.prefab;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import ortero.survivalcreativity.com.client.imagination.ImaginationManager;

/** What going to a private world, to build a prefab or to pick one from a build, asks of the player. */
final class SessionStart {
	private SessionStart() {
	}

	/**
	 * Whether {@code player} can leave for a private world now; if not, tells them why. A prefab
	 * being moved is put down, as it can't come along.
	 */
	static boolean prepare(LocalPlayer player) {
		if (ImaginationManager.INSTANCE.isEditing()) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_exit_imagination_first"));
			return false;
		}
		if (player.isDeadOrDying() || player.isSleeping()) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_cannot_start"));
			return false;
		}
		if (PrefabPlacement.INSTANCE.isMoving()) {
			PrefabPlacement.INSTANCE.stop();
		}
		return true;
	}
}
