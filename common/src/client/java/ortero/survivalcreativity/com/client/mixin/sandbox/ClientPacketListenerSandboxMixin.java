package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientSuggestionContext;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundMountScreenOpenPacket;
import net.minecraft.network.protocol.game.ClientboundOpenBookPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;
import ortero.survivalcreativity.com.client.sandbox.SandboxChat;

/**
 * Keeps two play connections apart. Handlers are entered first on the network thread, which
 * only queues the packet again for the render thread, so everything here checks for that.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerSandboxMixin {
	@Shadow
	@Final
	private ClientSuggestionContext suggestionsProvider;

	private boolean survivalcreativity$isPrivate() {
		return Sandbox.INSTANCE.owns((ClientPacketListener) (Object) this);
	}

	private static boolean survivalcreativity$onRenderThread() {
		return Minecraft.getInstance().isSameThread();
	}

	/** A packet of the real connection while the player is away from that world. */
	private boolean survivalcreativity$isHidden() {
		return survivalcreativity$onRenderThread() && Sandbox.INSTANCE.isBackground() && !survivalcreativity$isPrivate();
	}

	// —— The real server moves the player: they have to be there ——

	@Inject(method = "handleLogin", at = @At("HEAD"))
	private void survivalcreativity$login(ClientboundLoginPacket packet, CallbackInfo ci) {
		if (!survivalcreativity$onRenderThread()) {
			return;
		}
		if (survivalcreativity$isPrivate()) {
			Sandbox.INSTANCE.onSandboxLogin(Minecraft.getInstance());
		} else {
			survivalcreativity$returnFor(Sandbox.EndReason.WORLD_CHANGE);
		}
	}

	@Inject(method = "handleRespawn", at = @At("HEAD"))
	private void survivalcreativity$respawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
		survivalcreativity$returnFor(Sandbox.EndReason.WORLD_CHANGE);
	}

	@Inject(method = "handleConfigurationStart", at = @At("HEAD"))
	private void survivalcreativity$reconfigure(ClientboundStartConfigurationPacket packet, CallbackInfo ci) {
		survivalcreativity$returnFor(Sandbox.EndReason.WORLD_CHANGE);
	}

	@Inject(method = "handlePlayerCombatKill", at = @At("HEAD"))
	private void survivalcreativity$death(ClientboundPlayerCombatKillPacket packet, CallbackInfo ci) {
		if (!survivalcreativity$onRenderThread() || survivalcreativity$isPrivate()) {
			return;
		}
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && packet.playerId() == player.getId()) {
			survivalcreativity$returnFor(Sandbox.EndReason.DEATH);
		}
	}

	@Inject(method = "handleGameEvent", at = @At("HEAD"))
	private void survivalcreativity$credits(ClientboundGameEventPacket packet, CallbackInfo ci) {
		if (packet.getEvent() == ClientboundGameEventPacket.WIN_GAME) {
			survivalcreativity$returnFor(Sandbox.EndReason.WORLD_CHANGE);
		}
	}

	private void survivalcreativity$returnFor(Sandbox.EndReason reason) {
		if (survivalcreativity$onRenderThread() && !survivalcreativity$isPrivate()) {
			Sandbox.INSTANCE.end(Minecraft.getInstance(), reason);
		}
	}

	// —— Screens the real server opens on a player who isn't looking ——

	@Inject(method = "handleOpenScreen", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$openScreen(ClientboundOpenScreenPacket packet, CallbackInfo ci) {
		if (survivalcreativity$isHidden()) {
			survivalcreativity$refuseContainer(packet.getContainerId());
			ci.cancel();
		}
	}

	@Inject(method = "handleMountScreenOpen", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$mountScreen(ClientboundMountScreenOpenPacket packet, CallbackInfo ci) {
		if (survivalcreativity$isHidden()) {
			survivalcreativity$refuseContainer(packet.getContainerId());
			ci.cancel();
		}
	}

	private void survivalcreativity$refuseContainer(int containerId) {
		((ClientPacketListener) (Object) this).send(new ServerboundContainerClosePacket(containerId));
	}

	@Inject(method = "handleOpenBook", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$openBook(ClientboundOpenBookPacket packet, CallbackInfo ci) {
		if (survivalcreativity$isHidden()) {
			ci.cancel();
		}
	}

	@Inject(method = "handleOpenSignEditor", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$openSign(ClientboundOpenSignEditorPacket packet, CallbackInfo ci) {
		if (survivalcreativity$isHidden()) {
			ci.cancel();
		}
	}

	@Inject(method = "handleUpdateTags", at = @At("RETURN"))
	private void survivalcreativity$tagsChanged(ClientboundUpdateTagsPacket packet, CallbackInfo ci) {
		if (survivalcreativity$onRenderThread() && !survivalcreativity$isPrivate()) {
			Sandbox.INSTANCE.onRealTagsChanged();
		}
	}

	// —— Chat ——

	@Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$chatWithRealServer(String content, CallbackInfo ci) {
		if (survivalcreativity$isPrivate() && SandboxChat.sendToRealServer(content)) {
			ci.cancel();
		}
	}

	@Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$routeCommand(String command, CallbackInfo ci) {
		if (!survivalcreativity$isPrivate()) {
			return;
		}
		boolean known = !((ClientPacketListener) (Object) this).commandSuggestions()
			.parse(command, suggestionsProvider).parseResults().getContext().getNodes().isEmpty();
		if (SandboxChat.sendCommandToRealServer(command, known)) {
			ci.cancel();
		}
	}
}
