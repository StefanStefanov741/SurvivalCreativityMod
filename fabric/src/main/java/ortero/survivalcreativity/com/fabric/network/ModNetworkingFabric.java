package ortero.survivalcreativity.com.fabric.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import ortero.survivalcreativity.com.network.ShareImaginationC2SPayload;
import ortero.survivalcreativity.com.network.ShareImaginationS2CPayload;
import ortero.survivalcreativity.com.network.ShareRelay;

public final class ModNetworkingFabric {
	private ModNetworkingFabric() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().registerLarge(
			ShareImaginationC2SPayload.TYPE, ShareImaginationC2SPayload.CODEC, 2 * 1024 * 1024);
		PayloadTypeRegistry.clientboundPlay().registerLarge(
			ShareImaginationS2CPayload.TYPE, ShareImaginationS2CPayload.CODEC, 2 * 1024 * 1024);

		ServerPlayNetworking.registerGlobalReceiver(ShareImaginationC2SPayload.TYPE, (payload, context) ->
			ShareRelay.relay(payload, context.player(),
				player -> ServerPlayNetworking.canSend(player, ShareImaginationS2CPayload.TYPE),
				ServerPlayNetworking::send));
	}
}
