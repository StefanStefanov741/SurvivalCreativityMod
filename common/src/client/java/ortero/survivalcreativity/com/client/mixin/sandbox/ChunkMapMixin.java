package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;

import ortero.survivalcreativity.com.client.sandbox.SandboxServer;

@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
	@Shadow
	@Final
	private ServerLevel level;

	/** A private world that is closing gets deleted, so writing its chunks would be wasted work. */
	@Inject(method = "save", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$skipSaving(ChunkAccess chunk, CallbackInfoReturnable<Boolean> cir) {
		if (level.getServer() instanceof SandboxServer server && server.isClosing()) {
			cir.setReturnValue(false);
		}
	}
}
