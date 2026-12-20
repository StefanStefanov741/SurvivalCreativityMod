package ortero.survivalcreativity.com.client.imagination;

import net.minecraft.server.level.ServerLevel;

/** Tick lists don't know the level they belong to. Implemented by a mixin. */
public interface LevelTicksOwner {
	void survivalcreativity$setLevel(ServerLevel level);
}
