package ortero.survivalcreativity.com.client;

import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;

public interface PlatformHelper {
	PlatformHelper INSTANCE = loadHelper();

	boolean canSendC2S(CustomPacketPayload.Type<?> type);
	void sendC2S(CustomPacketPayload payload);

	/** A private server's thread is starting; called on that thread. */
	default void onSandboxServerStarting(MinecraftServer server) {
	}

	/** A private server has shut down completely; called on its thread. */
	default void onSandboxServerStopped(MinecraftServer server) {
	}

	/**
	 * Remembers what the loader itself keeps in the registries shared by the whole game, next to
	 * tags and item components.
	 *
	 * @param registries the registries of the world this belongs to
	 * @param privateWorld whether that is a private world rather than the real one
	 */
	default SharedRegistryData captureSharedRegistryData(RegistryAccess registries, boolean privateWorld) {
		return SharedRegistryData.NONE;
	}

	/**
	 * The game's own form of something to draw, if the loader passes it around in one of its own.
	 * Returned as is when it already is the game's, or has none.
	 */
	default SubmitNode unwrapSubmit(SubmitNode node) {
		return node;
	}

	interface SharedRegistryData {
		SharedRegistryData NONE = new SharedRegistryData() {
			@Override
			public void refresh(Registry<?> registry) {
			}

			@Override
			public void restore() {
			}
		};

		/** Takes over the current data of one registry. */
		void refresh(Registry<?> registry);

		/** Puts everything back. Tags and item components are already in place. */
		void restore();
	}

	private static PlatformHelper loadHelper() {
		try {
			return (PlatformHelper) Class.forName("ortero.survivalcreativity.com.client.FabricPlatformHelper")
				.getDeclaredConstructor().newInstance();
		} catch (Exception e1) {
			try {
				return (PlatformHelper) Class.forName("ortero.survivalcreativity.com.client.NeoForgePlatformHelper")
					.getDeclaredConstructor().newInstance();
			} catch (Exception e2) {
				throw new RuntimeException("No platform helper found!", e2);
			}
		}
	}
}
