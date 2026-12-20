package ortero.survivalcreativity.com.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;

import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.prefab.BuildPickSession;
import ortero.survivalcreativity.com.client.sandbox.Sandbox;

@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
	/**
	 * Only asked by the HUD, for whether to show health and the like. Creative mode while imagining
	 * or building a prefab doesn't hide what the player's survival body is going through.
	 */
	@ModifyReturnValue(method = "canHurtPlayer", at = @At("RETURN"))
	private boolean survivalcreativity$showRealCondition(boolean original) {
		return original || Sandbox.INSTANCE.realCondition() != null || ImaginationManager.INSTANCE.showsSurvivalCondition();
	}

	/** A ghost picking a build has no experience of its own to show. */
	@ModifyReturnValue(method = "hasExperience", at = @At("RETURN"))
	private boolean survivalcreativity$noGhostExperience(boolean original) {
		return original && !BuildPickSession.INSTANCE.isInCopy();
	}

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
