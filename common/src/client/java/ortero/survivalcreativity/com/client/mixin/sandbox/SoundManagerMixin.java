package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

/** The world that isn't on screen is silent. */
@Mixin(SoundManager.class)
public abstract class SoundManagerMixin {
	@Inject(method = "play", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$mutePlay(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
		if (Sandbox.INSTANCE.isBackground()) {
			cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
		}
	}

	@Inject(method = "playDelayed", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$mutePlayDelayed(SoundInstance sound, int delay, CallbackInfo ci) {
		if (Sandbox.INSTANCE.isBackground()) {
			ci.cancel();
		}
	}

	@Inject(method = "queueTickingSound", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$muteTicking(TickableSoundInstance sound, CallbackInfo ci) {
		if (Sandbox.INSTANCE.isBackground()) {
			ci.cancel();
		}
	}

	@Inject(
		method = "stop(Lnet/minecraft/resources/Identifier;Lnet/minecraft/sounds/SoundSource;)V",
		at = @At("HEAD"),
		cancellable = true
	)
	private void survivalcreativity$keepPlaying(Identifier sound, SoundSource source, CallbackInfo ci) {
		if (Sandbox.INSTANCE.isBackground()) {
			ci.cancel();
		}
	}
}
