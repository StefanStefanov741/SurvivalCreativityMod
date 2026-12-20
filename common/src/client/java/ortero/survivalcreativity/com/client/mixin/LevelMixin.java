package ortero.survivalcreativity.com.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import ortero.survivalcreativity.com.client.imagination.EditTracker;
import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.sandbox.SandboxServer;

/**
 * Track every block change during imagination (client + integrated server levels)
 * so disconnect can revert exactly those positions. Positions outside the initial
 * snapshot cube are captured lazily before the change lands.
 */
@Mixin(Level.class)
public abstract class LevelMixin {
	@Inject(
		method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
		at = @At("HEAD")
	)
	private void survivalcreativity$captureOutsideSnapshot(
		BlockPos pos,
		BlockState state,
		int flags,
		int recursionLeft,
		CallbackInfoReturnable<Boolean> cir
	) {
		ImaginationManager.INSTANCE.ensureSessionBlockCaptured((Level) (Object) this, pos);
	}

	@Inject(
		method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
		at = @At("RETURN")
	)
	private void survivalcreativity$trackSessionDirty(
		BlockPos pos,
		BlockState state,
		int flags,
		int recursionLeft,
		CallbackInfoReturnable<Boolean> cir
	) {
		if (!cir.getReturnValueZ()) {
			return;
		}
		Level self = (Level) (Object) this;
		EditTracker.INSTANCE.onBlockChanged(self, pos);
		SandboxServer.onChanged(self, pos);
		ImaginationManager.INSTANCE.onSessionBlockChanged(pos, state);
	}

	/** A machine's work is the player's doing if the machine is. */
	@WrapOperation(
		method = "tickBlockEntities",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/TickingBlockEntity;tick()V")
	)
	private void survivalcreativity$machineWorks(TickingBlockEntity machine, Operation<Void> original) {
		if (this instanceof EditTracker.TrackedLevel tracked) {
			tracked.survivalcreativity$setBackground(EditTracker.INSTANCE.isBackground(machine.getPos()));
			original.call(machine);
			tracked.survivalcreativity$setBackground(true);
		} else {
			original.call(machine);
		}
	}
}
