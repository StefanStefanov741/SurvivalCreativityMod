package ortero.survivalcreativity.com.client.mixin;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import ortero.survivalcreativity.com.client.imagination.EditTracker;

/** Writing a sign or filling a chest is an edit too, though the block stays the same. */
@Mixin(BlockEntity.class)
public abstract class BlockEntityMixin {
	@Shadow
	protected @Nullable Level level;
	@Shadow
	@Final
	protected BlockPos worldPosition;

	@Inject(method = "setChanged()V", at = @At("HEAD"))
	private void survivalcreativity$contentsChanged(CallbackInfo ci) {
		if (level != null) {
			EditTracker.INSTANCE.onBlockChanged(level, worldPosition);
		}
	}
}
