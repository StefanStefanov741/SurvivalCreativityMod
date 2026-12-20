package ortero.survivalcreativity.com.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;

import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.prefab.BuildPickSession;
import ortero.survivalcreativity.com.client.prefab.PrefabPlacement;
import ortero.survivalcreativity.com.client.prefab.PrefabSession;
import ortero.survivalcreativity.com.client.sandbox.Sandbox;

/**
 * Arm quit-guard + restore survival player before any disconnect/save path runs.
 * Clear the in-memory quit-guard after disconnect completes (pending revert file remains).
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Inject(method = "disconnectWithSavingScreen", at = @At("HEAD"))
	private void survivalcreativity$beforeSavingQuit(CallbackInfo ci) {
		Sandbox.INSTANCE.onRealDisconnect((Minecraft) (Object) this);
		ImaginationManager.INSTANCE.prepareForWorldSave((Minecraft) (Object) this);
	}

	@Inject(method = "disconnectWithSavingScreen", at = @At("RETURN"))
	private void survivalcreativity$afterSavingQuit(CallbackInfo ci) {
		ImaginationManager.INSTANCE.onDisconnectFinished();
	}

	@Inject(method = "disconnectWithProgressScreen", at = @At("HEAD"))
	private void survivalcreativity$beforeProgressQuit(CallbackInfo ci) {
		Sandbox.INSTANCE.onRealDisconnect((Minecraft) (Object) this);
		ImaginationManager.INSTANCE.prepareForWorldSave((Minecraft) (Object) this);
	}

	@Inject(method = "disconnectWithProgressScreen", at = @At("RETURN"))
	private void survivalcreativity$afterProgressQuit(CallbackInfo ci) {
		ImaginationManager.INSTANCE.onDisconnectFinished();
	}

	@Inject(method = "disconnectWithProgressScreen(Z)V", at = @At("HEAD"))
	private void survivalcreativity$beforeProgressQuitFlag(boolean transfer, CallbackInfo ci) {
		Sandbox.INSTANCE.onRealDisconnect((Minecraft) (Object) this);
		ImaginationManager.INSTANCE.prepareForWorldSave((Minecraft) (Object) this);
	}

	@Inject(method = "disconnectWithProgressScreen(Z)V", at = @At("RETURN"))
	private void survivalcreativity$afterProgressQuitFlag(boolean transfer, CallbackInfo ci) {
		ImaginationManager.INSTANCE.onDisconnectFinished();
	}

	@Inject(method = "disconnectFromWorld", at = @At("HEAD"))
	private void survivalcreativity$beforeDisconnectFromWorld(Component reason, CallbackInfo ci) {
		Sandbox.INSTANCE.onRealDisconnect((Minecraft) (Object) this);
		ImaginationManager.INSTANCE.prepareForWorldSave((Minecraft) (Object) this);
	}

	@Inject(method = "disconnectFromWorld", at = @At("RETURN"))
	private void survivalcreativity$afterDisconnectFromWorld(Component reason, CallbackInfo ci) {
		ImaginationManager.INSTANCE.onDisconnectFinished();
	}

	@Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V", at = @At("HEAD"))
	private void survivalcreativity$beforeDisconnect2(Screen screen, boolean glitchlessLeaving, CallbackInfo ci) {
		Sandbox.INSTANCE.onRealDisconnect((Minecraft) (Object) this);
		ImaginationManager.INSTANCE.prepareForWorldSave((Minecraft) (Object) this);
	}

	@Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V", at = @At("RETURN"))
	private void survivalcreativity$afterDisconnect2(Screen screen, boolean glitchlessLeaving, CallbackInfo ci) {
		ImaginationManager.INSTANCE.onDisconnectFinished();
	}

	@Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At("HEAD"))
	private void survivalcreativity$beforeDisconnect3(Screen screen, boolean glitchlessLeaving, boolean transfer, CallbackInfo ci) {
		Sandbox.INSTANCE.onRealDisconnect((Minecraft) (Object) this);
		ImaginationManager.INSTANCE.prepareForWorldSave((Minecraft) (Object) this);
	}

	@Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At("RETURN"))
	private void survivalcreativity$afterDisconnect3(Screen screen, boolean glitchlessLeaving, boolean transfer, CallbackInfo ci) {
		ImaginationManager.INSTANCE.onDisconnectFinished();
	}

	/**
	 * While placing a prefab, a right click sets it in place instead of using the held item. In
	 * the sky world, sneak + right click with an empty hand moves the green figure. While picking a
	 * build, only the corner blocks can be used.
	 */
	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$setPrefabInPlace(CallbackInfo ci) {
		Minecraft self = (Minecraft) (Object) this;
		if (BuildPickSession.INSTANCE.onUse(self) || PrefabPlacement.INSTANCE.onUse(self) || PrefabSession.INSTANCE.onSneakUse(self)) {
			ci.cancel();
		}
	}

	/** The game moves on to the other hand when what is in view didn't react to the first. */
	@Inject(
		method = "startUseItem",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getItemInHand(Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/item/ItemStack;"),
		cancellable = true
	)
	private void survivalcreativity$pickUpPrefab(CallbackInfo ci, @Local InteractionHand hand) {
		Minecraft self = (Minecraft) (Object) this;
		if (hand == InteractionHand.OFF_HAND && self.player.getMainHandItem().isEmpty()
			&& PrefabPlacement.INSTANCE.onEmptyHandUse(self)) {
			ci.cancel();
		}
	}

	/** While picking a build, a left click only ever takes a corner block back. */
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$pickBuildAttack(CallbackInfoReturnable<Boolean> cir) {
		if (BuildPickSession.INSTANCE.onAttack((Minecraft) (Object) this)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$pickBuildHoldAttack(boolean down, CallbackInfo ci) {
		if (BuildPickSession.INSTANCE.isInCopy()) {
			ci.cancel();
		}
	}

	@Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$pickBuildPickBlock(CallbackInfo ci) {
		if (BuildPickSession.INSTANCE.isInCopy()) {
			ci.cancel();
		}
	}

	/** Reconfiguration / server switch tears the level down: never leave a private world behind. */
	@Inject(method = "clearClientLevel", at = @At("HEAD"))
	private void survivalcreativity$beforeClearClientLevel(Screen screen, CallbackInfo ci) {
		Sandbox.INSTANCE.end((Minecraft) (Object) this, Sandbox.EndReason.WORLD_CHANGE);
	}
}
