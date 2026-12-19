package ortero.survivalcreativity.com.client.sandbox;

import java.util.Optional;
import java.util.function.Function;

import net.minecraft.client.server.IntegratedPlayerList;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.level.storage.PlayerDataStorage;

/** Joins the player with the state the feature prepared, and never writes player files. */
final class SandboxPlayerList extends IntegratedPlayerList {
	private final SandboxWorld world;

	SandboxPlayerList(
		SandboxServer server,
		LayeredRegistryAccess<RegistryLayer> registries,
		PlayerDataStorage storage,
		SandboxWorld world
	) {
		super(server, registries, storage);
		this.world = world;
	}

	@Override
	public Optional<CompoundTag> loadPlayerData(NameAndId nameAndId) {
		return Optional.of(world.playerData());
	}

	@Override
	protected void save(ServerPlayer player) {
	}

	@Override
	public void broadcastSystemMessage(Component message, Function<ServerPlayer, Component> playerMessages, boolean overlay) {
		// "You joined the game" would be confusing: as far as anyone can tell, you never left.
		if (message.getContents() instanceof TranslatableContents contents
			&& contents.getKey().startsWith("multiplayer.player.")) {
			return;
		}
		super.broadcastSystemMessage(message, playerMessages, overlay);
	}
}
