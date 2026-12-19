package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Options;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

@Mixin(Options.class)
public abstract class OptionsMixin {
	@Inject(method = "setServerRenderDistance", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$keepVisibleDistance(int distance, CallbackInfo ci) {
		if (Sandbox.INSTANCE.rememberRenderDistance(distance)) {
			ci.cancel();
		}
	}
}
