package ortero.survivalcreativity.com.client.mixin;

import net.minecraft.client.server.IntegratedServer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;
import ortero.survivalcreativity.com.client.sandbox.SandboxServer;

/**
 * Singleplayer: the world is frozen while the player is in a private one, exactly as if the
 * game were paused (the server still answers the connection). Pausing the private world, on
 * the other hand, must not stop a world that was opened to LAN.
 */
@Mixin(IntegratedServer.class)
public abstract class IntegratedServerMixin {
	@ModifyExpressionValue(
		method = "tickServer",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;isPaused()Z")
	)
	private boolean survivalcreativity$pauseTheRightWorld(boolean paused) {
		IntegratedServer self = (IntegratedServer) (Object) this;
		if (self instanceof SandboxServer || !Sandbox.INSTANCE.isInside()) {
			return paused;
		}
		return Sandbox.INSTANCE.shouldFreeze(self);
	}
}
