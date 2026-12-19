package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

@Mixin(ClientHandshakePacketListenerImpl.class)
public abstract class ClientHandshakeDisconnectMixin {
	@Shadow
	@Final
	private Connection connection;

	@Inject(method = "onDisconnect", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$privateConnectionClosed(DisconnectionDetails details, CallbackInfo ci) {
		if (Sandbox.INSTANCE.onConnectionLost(connection)) {
			ci.cancel();
		}
	}
}
