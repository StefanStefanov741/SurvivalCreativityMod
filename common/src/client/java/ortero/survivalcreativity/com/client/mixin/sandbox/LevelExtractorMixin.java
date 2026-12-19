package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.renderer.extract.LevelExtractor;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

/** Block and light changes in the world that isn't on screen must not rebuild chunks of the one that is. */
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {
	@Inject(
		method = {
			"blockChanged",
			"setBlockDirty(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V",
			"setBlocksDirty",
			"setSectionDirtyWithNeighbors",
			"setSectionRangeDirty",
			"setSectionDirty(III)V"
		},
		at = @At("HEAD"),
		cancellable = true
	)
	private void survivalcreativity$ignoreHiddenWorld(CallbackInfo ci) {
		if (Sandbox.INSTANCE.isBackground()) {
			ci.cancel();
		}
	}
}
