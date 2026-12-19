package ortero.survivalcreativity.com.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;

import ortero.survivalcreativity.com.client.imagination.ImaginationManager;

@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
	@Inject(method = "destroyBlock", at = @At("RETURN"))
	private void survivalcreativity$recordPlayerBreak(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			ImaginationManager.INSTANCE.recordPlayerBlockEdit(pos);
		}
	}

	@Inject(method = "useItemOn", at = @At("RETURN"))
	private void survivalcreativity$recordPlayerPlace(
		LocalPlayer player,
		InteractionHand hand,
		BlockHitResult hit,
		CallbackInfoReturnable<InteractionResult> cir
	) {
		InteractionResult result = cir.getReturnValue();
		if (result != null && result.consumesAction()) {
			ImaginationManager.INSTANCE.recordPlayerBlockEdit(hit.getBlockPos());
			ImaginationManager.INSTANCE.recordPlayerBlockEdit(hit.getBlockPos().relative(hit.getDirection()));
		}
	}
}
