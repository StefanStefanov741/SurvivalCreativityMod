package ortero.survivalcreativity.com.client.mixin;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Player;

import ortero.survivalcreativity.com.client.prefab.PrefabHud;
import ortero.survivalcreativity.com.client.sandbox.Sandbox;

/**
 * Draws the prefab builder instructions on top of the regular HUD. In a private world the hearts,
 * hunger, armor and air are those of the player's body in the real one, see {@link Sandbox#realCondition()}.
 */
@Mixin(Hud.class)
public abstract class HudMixin {
	@Inject(method = "extractRenderState", at = @At("RETURN"))
	private void survivalcreativity$prefabInstructions(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		PrefabHud.extract(graphics);
	}

	/** Whose condition to show. */
	@ModifyReturnValue(method = "getCameraPlayer", at = @At("RETURN"))
	private @Nullable Player survivalcreativity$showRealCondition(@Nullable Player original) {
		Player body = Sandbox.INSTANCE.realCondition();
		return body != null ? body : original;
	}

	/** The items are still the ones at hand. */
	@WrapOperation(
		method = "extractItemHotbar",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;getCameraPlayer()Lnet/minecraft/world/entity/player/Player;")
	)
	private @Nullable Player survivalcreativity$ownHotbar(Hud hud, Operation<Player> original) {
		return Sandbox.INSTANCE.realCondition() == null
			? original.call(hud)
			: Minecraft.getInstance().getCameraEntity() instanceof Player player ? player : null;
	}
}
