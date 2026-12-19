package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.network.DisconnectionDetails;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

/** Losing a private connection must never disconnect the player from their real server. */
@Mixin({ClientCommonPacketListenerImpl.class, ClientConfigurationPacketListenerImpl.class})
public abstract class ClientListenerDisconnectMixin {
	@Inject(method = "onDisconnect", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$privateConnectionClosed(DisconnectionDetails details, CallbackInfo ci) {
		if (Sandbox.INSTANCE.onConnectionLost(((ClientCommonPacketListenerAccessor) this).survivalcreativity$getConnection())) {
			ci.cancel();
		}
	}
}
