package ortero.survivalcreativity.com.client.mixin;

import java.util.function.BooleanSupplier;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.ticks.LevelTicks;

import ortero.survivalcreativity.com.client.imagination.EditTracker;
import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.imagination.ImaginationWorldControls;
import ortero.survivalcreativity.com.client.imagination.LevelTicksOwner;
import ortero.survivalcreativity.com.client.sandbox.SandboxServer;

/**
 * Imagination "fire spread off" — stop fire from spreading without freezing fire age/out.
 * Also keeps track of why things happen in the world, see {@link EditTracker}.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin implements EditTracker.TrackedLevel {
	@Shadow
	@Final
	private LevelTicks<Block> blockTicks;
	@Shadow
	@Final
	private LevelTicks<Fluid> fluidTicks;

	@Unique
	private boolean survivalcreativity$background;

	@Override
	public boolean survivalcreativity$isBackground() {
		return survivalcreativity$background;
	}

	@Override
	public void survivalcreativity$setBackground(boolean background) {
		survivalcreativity$background = background;
	}

	@Inject(method = "canSpreadFireAround", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$disableFireSpread(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
		if (ImaginationWorldControls.INSTANCE.isFireSpreadDisabled()) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "<init>", at = @At("RETURN"))
	private void survivalcreativity$knowTicks(CallbackInfo ci) {
		ServerLevel self = (ServerLevel) (Object) this;
		((LevelTicksOwner) blockTicks).survivalcreativity$setLevel(self);
		((LevelTicksOwner) fluidTicks).survivalcreativity$setLevel(self);
	}

	@Inject(method = "tick(Ljava/util/function/BooleanSupplier;)V", at = @At("HEAD"))
	private void survivalcreativity$beginTick(BooleanSupplier haveTime, CallbackInfo ci) {
		survivalcreativity$background = true;
	}

	@Inject(method = "tick(Ljava/util/function/BooleanSupplier;)V", at = @At("RETURN"))
	private void survivalcreativity$endTick(BooleanSupplier haveTime, CallbackInfo ci) {
		survivalcreativity$background = false;
	}

	@Inject(method = "tickBlock", at = @At("HEAD"))
	private void survivalcreativity$beginBlock(BlockPos pos, Block type, CallbackInfo ci) {
		survivalcreativity$background = EditTracker.INSTANCE.isBackground(pos);
	}

	@Inject(method = "tickBlock", at = @At("RETURN"))
	private void survivalcreativity$endBlock(BlockPos pos, Block type, CallbackInfo ci) {
		survivalcreativity$background = true;
	}

	@Inject(method = "tickFluid", at = @At("HEAD"))
	private void survivalcreativity$beginFluid(BlockPos pos, Fluid type, CallbackInfo ci) {
		survivalcreativity$background = EditTracker.INSTANCE.isBackground(pos);
	}

	@Inject(method = "tickFluid", at = @At("RETURN"))
	private void survivalcreativity$endFluid(BlockPos pos, Fluid type, CallbackInfo ci) {
		survivalcreativity$background = true;
	}

	@Inject(method = "doBlockEvent", at = @At("HEAD"))
	private void survivalcreativity$beginEvent(BlockEventData event, CallbackInfoReturnable<Boolean> cir) {
		survivalcreativity$background = EditTracker.INSTANCE.isBackground(event.pos());
	}

	@Inject(method = "doBlockEvent", at = @At("RETURN"))
	private void survivalcreativity$endEvent(BlockEventData event, CallbackInfoReturnable<Boolean> cir) {
		survivalcreativity$background = true;
	}

	@Inject(method = "tickNonPassenger", at = @At("HEAD"))
	private void survivalcreativity$beginEntity(Entity entity, CallbackInfo ci) {
		survivalcreativity$background = EditTracker.INSTANCE.isBackground(entity);
	}

	@Inject(method = "tickNonPassenger", at = @At("RETURN"))
	private void survivalcreativity$endEntity(Entity entity, CallbackInfo ci) {
		survivalcreativity$background = true;
	}

	@WrapOperation(
		method = "tickChunk",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;randomTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V")
	)
	private void survivalcreativity$randomBlock(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, Operation<Void> original) {
		survivalcreativity$background = EditTracker.INSTANCE.isBackground(pos);
		original.call(state, level, pos, random);
		survivalcreativity$background = true;
	}

	@WrapOperation(
		method = "tickChunk",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;randomTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V")
	)
	private void survivalcreativity$randomFluid(FluidState state, ServerLevel level, BlockPos pos, RandomSource random, Operation<Void> original) {
		survivalcreativity$background = EditTracker.INSTANCE.isBackground(pos);
		original.call(state, level, pos, random);
		survivalcreativity$background = true;
	}

	@Inject(method = "blockEvent", at = @At("HEAD"))
	private void survivalcreativity$eventScheduled(BlockPos pos, Block block, int b0, int b1, CallbackInfo ci) {
		EditTracker.INSTANCE.onScheduled((ServerLevel) (Object) this, pos);
	}

	@Inject(method = "addEntity", at = @At("HEAD"))
	private void survivalcreativity$entityAdded(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		ServerLevel self = (ServerLevel) (Object) this;
		EditTracker.INSTANCE.onEntityAdded(self, entity);
		ImaginationManager.INSTANCE.onSessionEntityAdded(entity);
		SandboxServer.onChanged(self, entity.blockPosition());
	}
}
