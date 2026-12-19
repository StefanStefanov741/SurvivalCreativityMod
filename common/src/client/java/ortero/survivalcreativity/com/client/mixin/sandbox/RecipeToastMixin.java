package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.components.toasts.RecipeToast;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

/** Recipes "unlocked" in a private world must not join a pop-up that is already showing either. */
@Mixin(RecipeToast.class)
public abstract class RecipeToastMixin {
	@Inject(method = "addOrUpdate", at = @At("HEAD"), cancellable = true)
	private static void survivalcreativity$quietProgress(CallbackInfo ci) {
		if (Sandbox.INSTANCE.isSandboxContext()) {
			ci.cancel();
		}
	}
}
