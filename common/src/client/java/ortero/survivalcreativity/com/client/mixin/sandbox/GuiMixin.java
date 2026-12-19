package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

@Mixin(Gui.class)
public abstract class GuiMixin {
	/** The hidden world can't close your screen, and anything it opens belongs to what you see. */
	@Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$routeScreen(Screen screen, CallbackInfo ci) {
		if (Sandbox.INSTANCE.redirectScreen(screen)) {
			ci.cancel();
		}
	}
}
