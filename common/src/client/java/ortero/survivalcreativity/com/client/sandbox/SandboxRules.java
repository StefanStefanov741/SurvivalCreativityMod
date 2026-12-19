package ortero.survivalcreativity.com.client.sandbox;

import net.minecraft.world.level.gamerules.GameRules;

/** Game rules shared by every private world: it only changes when the player changes it. */
public final class SandboxRules {
	private SandboxRules() {
	}

	public static void applyQuietWorld(SandboxServer server) {
		GameRules rules = server.getGameRules();
		rules.set(GameRules.RANDOM_TICK_SPEED, 0, server);
		rules.set(GameRules.SPAWN_MOBS, false, server);
		rules.set(GameRules.SPAWN_PATROLS, false, server);
		rules.set(GameRules.SPAWN_PHANTOMS, false, server);
		rules.set(GameRules.SPAWN_WANDERING_TRADERS, false, server);
		rules.set(GameRules.SHOW_ADVANCEMENT_MESSAGES, false, server);
		rules.set(GameRules.RESPAWN_RADIUS, 0, server);
	}
}
