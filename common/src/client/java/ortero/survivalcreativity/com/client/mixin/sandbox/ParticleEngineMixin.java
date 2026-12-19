package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

/** Particles of the world that isn't on screen would otherwise float around in the one that is. */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
	@Inject(method = "add", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$skipAdd(Particle particle, CallbackInfo ci) {
		if (Sandbox.INSTANCE.isBackground()) {
			ci.cancel();
		}
	}

	@Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$skipCreate(
		ParticleOptions options, double x, double y, double z, double xa, double ya, double za, CallbackInfoReturnable<Particle> cir
	) {
		if (Sandbox.INSTANCE.isBackground()) {
			cir.setReturnValue(null);
		}
	}

	@Inject(
		method = "createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;)V",
		at = @At("HEAD"),
		cancellable = true
	)
	private void survivalcreativity$skipEmitter(Entity entity, ParticleOptions options, CallbackInfo ci) {
		if (Sandbox.INSTANCE.isBackground()) {
			ci.cancel();
		}
	}

	@Inject(
		method = "createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;I)V",
		at = @At("HEAD"),
		cancellable = true
	)
	private void survivalcreativity$skipTimedEmitter(Entity entity, ParticleOptions options, int lifetime, CallbackInfo ci) {
		if (Sandbox.INSTANCE.isBackground()) {
			ci.cancel();
		}
	}
}
