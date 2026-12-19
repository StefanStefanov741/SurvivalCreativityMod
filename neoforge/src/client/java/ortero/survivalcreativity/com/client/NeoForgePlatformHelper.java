package ortero.survivalcreativity.com.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;

import ortero.survivalcreativity.com.neoforge.client.SharedDataMaps;
import ortero.survivalcreativity.com.neoforge.client.mixin.ServerLifecycleHooksAccessor;

public class NeoForgePlatformHelper implements PlatformHelper {
	@Override
	public boolean canSendC2S(CustomPacketPayload.Type<?> type) {
		Minecraft client = Minecraft.getInstance();
		return client.getConnection() != null && client.getConnection().hasChannel(type);
	}

	@Override
	public void sendC2S(CustomPacketPayload payload) {
		Minecraft client = Minecraft.getInstance();
		if (client.getConnection() != null) {
			client.getConnection().send(payload);
		}
	}

	/**
	 * NeoForge and mods look up "the" running server. On a remote server there is none, so a
	 * private one takes that place; in singleplayer the real one keeps it.
	 */
	@Override
	public void onSandboxServerStarting(MinecraftServer server) {
		if (ServerLifecycleHooksAccessor.survivalcreativity$getCurrentServer() == null) {
			ServerLifecycleHooksAccessor.survivalcreativity$setCurrentServer(server);
		}
	}

	@Override
	public void onSandboxServerStopped(MinecraftServer server) {
		if (ServerLifecycleHooksAccessor.survivalcreativity$getCurrentServer() == server) {
			ServerLifecycleHooksAccessor.survivalcreativity$setCurrentServer(null);
		}
	}

	@Override
	public SharedRegistryData captureSharedRegistryData(RegistryAccess registries, boolean privateWorld) {
		return new SharedDataMaps(registries, privateWorld);
	}
}
