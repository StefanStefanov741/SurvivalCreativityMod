package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

@Mixin(Minecraft.class)
public abstract class MinecraftTickMixin {
	/** Before the visible world ticks — and also while it is paused: the real server never waits. */
	@Inject(method = "tick", at = @At("HEAD"))
	private void survivalcreativity$tickOtherWorld(CallbackInfo ci) {
		Sandbox.INSTANCE.tick((Minecraft) (Object) this);
	}
}
