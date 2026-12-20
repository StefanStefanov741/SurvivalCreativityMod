package ortero.survivalcreativity.com.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

import ortero.survivalcreativity.com.client.imagination.EditTracker;

/** Finishing touches on newly generated terrain (water starts flowing, …) are nobody's edits. */
@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {
	@Inject(method = "postProcessGeneration", at = @At("HEAD"))
	private void survivalcreativity$beginTerrain(ServerLevel level, CallbackInfo ci, @Share("before") LocalBooleanRef before) {
		EditTracker.TrackedLevel tracked = (EditTracker.TrackedLevel) level;
		before.set(tracked.survivalcreativity$isBackground());
		tracked.survivalcreativity$setBackground(true);
	}

	@Inject(method = "postProcessGeneration", at = @At("RETURN"))
	private void survivalcreativity$endTerrain(ServerLevel level, CallbackInfo ci, @Share("before") LocalBooleanRef before) {
		((EditTracker.TrackedLevel) level).survivalcreativity$setBackground(before.get());
	}
}
