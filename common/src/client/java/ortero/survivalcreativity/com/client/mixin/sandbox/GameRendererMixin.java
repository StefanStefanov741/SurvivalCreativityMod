package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Inject(method = "checkEntityPostEffect", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$keepScreenEffect(Entity entity, CallbackInfo ci) {
		if (Sandbox.INSTANCE.isBackground()) {
			ci.cancel();
		}
	}
}
