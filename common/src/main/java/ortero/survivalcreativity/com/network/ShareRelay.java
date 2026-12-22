package ortero.survivalcreativity.com.network;

import java.util.function.BiConsumer;
import java.util.function.Predicate;

import net.minecraft.server.level.ServerPlayer;

import ortero.survivalcreativity.com.SurvivalCreativityMod;

/**
 * The server's part in sharing an imagination too large for chat: it passes it on to every
 * other player who has the mod. Each loader only says how to tell who has it, and how to send.
 */
public final class ShareRelay {
	private ShareRelay() {
	}

	public static void relay(ShareImaginationC2SPayload payload, ServerPlayer sender, Predicate<ServerPlayer> hasMod,
		BiConsumer<ServerPlayer, ShareImaginationS2CPayload> send) {
		ShareImaginationS2CPayload outbound = new ShareImaginationS2CPayload(
			payload.shareId(),
			sender.getGameProfile().name(),
			payload.imaginationName(),
			payload.data()
		);
		for (ServerPlayer player : sender.level().getServer().getPlayerList().getPlayers()) {
			if (!player.getUUID().equals(sender.getUUID()) && hasMod.test(player)) {
				send.accept(player, outbound);
			}
		}
		SurvivalCreativityMod.LOGGER.info(
			"{} shared large imagination \"{}\" ({} bytes nbt)",
			sender.getGameProfile().name(),
			payload.imaginationName(),
			payload.data().sizeInBytes()
		);
	}
}
