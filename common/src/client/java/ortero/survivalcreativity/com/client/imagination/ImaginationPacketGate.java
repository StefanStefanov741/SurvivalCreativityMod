package ortero.survivalcreativity.com.client.imagination;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundChatAckPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundChatSessionUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundCommandSuggestionPacket;
import net.minecraft.network.protocol.game.ServerboundConfigurationAcknowledgedPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;

/**
 * Multiplayer imagination stays in the live world: outbound gameplay packets are denied
 * by default (only AFK heartbeats, teleport ACKs, chat/commands and connection upkeep pass)
 * and inbound packets that would yank creative mode or inventory are ignored.
 * Position teleports are ACKed separately (see ImaginationManager.acknowledgeServerTeleport).
 */
public final class ImaginationPacketGate {
	private ImaginationPacketGate() {
	}

	/**
	 * While imagining on a server, gameplay packets are denied by default: anything that
	 * acts on the real body (punches, hotbar, sneak/sprint, gamemode switcher, ...) would
	 * reach plugins and anti-cheat as real actions with the real survival inventory — e.g.
	 * a punch counts as a left-click with a lobby compass and moves you between servers.
	 * Only what keeps the connection healthy is let through.
	 */
	public static boolean shouldBlockOutbound(Packet<?> packet) {
		ImaginationManager manager = ImaginationManager.INSTANCE;
		if (!manager.isRemoteEditing()) {
			return false;
		}
		if (!isGamePacket(packet)) {
			// keep-alive, pong, client settings, custom payloads, resource packs, configuration
			return false;
		}
		if (packet instanceof ServerboundMovePlayerPacket) {
			// Allow only the AFK heartbeat / teleport-confirm moves we inject
			return !manager.isSendingIdleHeartbeat();
		}
		return !(packet instanceof ServerboundAcceptTeleportationPacket
			|| packet instanceof ServerboundChatPacket
			|| packet instanceof ServerboundChatCommandPacket
			|| packet instanceof ServerboundChatCommandSignedPacket
			|| packet instanceof ServerboundChatAckPacket
			|| packet instanceof ServerboundChatSessionUpdatePacket
			|| packet instanceof ServerboundCommandSuggestionPacket
			|| packet instanceof ServerboundClientTickEndPacket
			|| packet instanceof ServerboundChunkBatchReceivedPacket
			|| packet instanceof ServerboundConfigurationAcknowledgedPacket
			|| packet instanceof ServerboundPlayerLoadedPacket
			|| packet instanceof ServerboundClientCommandPacket);
	}

	private static boolean isGamePacket(Packet<?> packet) {
		return packet.getClass().getPackageName().equals(GAME_PACKAGE);
	}

	private static final String GAME_PACKAGE = ServerboundMovePlayerPacket.class.getPackageName();

	public static boolean shouldBlockInbound(Packet<?> packet) {
		ImaginationManager manager = ImaginationManager.INSTANCE;
		if (!manager.isRemoteEditing()) {
			return false;
		}
		// Yank-prevention only. Chat, joins, chunks, entities stay live.
		// Player position is handled specially (ACK without applying) in ClientPacketListenerMixin.
		if (packet instanceof ClientboundPlayerAbilitiesPacket
			|| packet instanceof ClientboundSetPlayerInventoryPacket
			|| packet instanceof ClientboundContainerSetSlotPacket
			|| packet instanceof ClientboundContainerSetContentPacket
			|| packet instanceof ClientboundSetHealthPacket) {
			return true;
		}
		if (packet instanceof ClientboundHurtAnimationPacket hurt) {
			var player = net.minecraft.client.Minecraft.getInstance().player;
			return player != null && hurt.id() == player.getId();
		}
		if (packet instanceof ClientboundDamageEventPacket damage) {
			var player = net.minecraft.client.Minecraft.getInstance().player;
			return player != null && damage.entityId() == player.getId();
		}
		if (packet instanceof ClientboundGameEventPacket gameEvent) {
			return gameEvent.getEvent() == ClientboundGameEventPacket.CHANGE_GAME_MODE;
		}
		return false;
	}
}
