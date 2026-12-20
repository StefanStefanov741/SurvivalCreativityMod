package ortero.survivalcreativity.com.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
	/**
	 * The world that isn't on screen is silent, except for the player's own body in it: being hit
	 * there has to be noticed. It stands somewhere else entirely, so this comes from no direction.
	 */
	@Inject(method = "playSound", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$hearOwnBody(SoundEvent sound, float volume, float pitch, CallbackInfo ci) {
		LocalPlayer self = (LocalPlayer) (Object) this;
		if (Sandbox.INSTANCE.isBodyLeftBehind(self)) {
			ci.cancel();
			Sandbox.INSTANCE.inForeground(() -> Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(
				sound.location(), self.getSoundSource(), volume, pitch, SoundInstance.createUnseededRandom(),
				false, 0, SoundInstance.Attenuation.NONE, 0.0, 0.0, 0.0, true)));
		}
	}
}
