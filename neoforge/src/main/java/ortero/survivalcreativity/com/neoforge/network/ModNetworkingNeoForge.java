package ortero.survivalcreativity.com.neoforge.network;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import ortero.survivalcreativity.com.network.ShareImaginationC2SPayload;
import ortero.survivalcreativity.com.network.ShareImaginationS2CPayload;
import ortero.survivalcreativity.com.network.ShareRelay;
import ortero.survivalcreativity.com.client.imagination.ImaginationShare;

public final class ModNetworkingNeoForge {
	private ModNetworkingNeoForge() {
	}

	public static void register(IEventBus modBus) {
		modBus.addListener(ModNetworkingNeoForge::onRegisterPayloads);
	}

	private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
		// Optional: the mod must still join vanilla/Paper servers that do not have this channel.
		var registrar = event.registrar("1").optional();
		registrar.playToServer(
			ShareImaginationC2SPayload.TYPE,
			ShareImaginationC2SPayload.CODEC,
			ModNetworkingNeoForge::handleC2S
		);
		registrar.playToClient(
			ShareImaginationS2CPayload.TYPE,
			ShareImaginationS2CPayload.CODEC,
			(payload, context) -> {
				ImaginationShare.handleLargeShareReceived(
					payload.shareId(),
					payload.senderName(),
					payload.imaginationName(),
					payload.data()
				);
			}
		);
	}

	private static void handleC2S(ShareImaginationC2SPayload payload, IPayloadContext context) {
		if (!(context.player() instanceof ServerPlayer sender)) {
			return;
		}
		ShareRelay.relay(payload, sender,
			player -> player.connection.hasChannel(ShareImaginationS2CPayload.TYPE),
			(player, outbound) -> PacketDistributor.sendToPlayer(player, outbound));
	}
}
