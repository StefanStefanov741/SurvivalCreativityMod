package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.network.DisconnectionDetails;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;

import ortero.survivalcreativity.com.client.sandbox.SandboxServer;

/**
 * Why a private server sent the player away. Only the server knows: by the time the player's
 * side notices, all that is left is "Disconnected".
 */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerKickMixin {
	@Shadow
	@Final
	protected MinecraftServer server;

	@Inject(method = "disconnect(Lnet/minecraft/network/DisconnectionDetails;)V", at = @At("HEAD"))
	private void survivalcreativity$rememberWhy(DisconnectionDetails details, CallbackInfo ci) {
		if (server instanceof SandboxServer sandbox) {
			sandbox.onPlayerTurnedAway(details.reason());
		}
	}
}
