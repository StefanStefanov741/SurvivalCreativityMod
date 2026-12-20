package ortero.survivalcreativity.com.client.mixin;

import org.joml.Vector2i;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;

import ortero.survivalcreativity.com.client.prefab.PrefabPlacement;

/** Scrolling that moves a prefab being placed must not also change the selected hotbar slot. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	@ModifyExpressionValue(
		method = "onScroll",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ScrollWheelHandler;onMouseScroll(DD)Lorg/joml/Vector2i;")
	)
	private Vector2i survivalcreativity$movePrefab(Vector2i wheel) {
		// Some systems turn the wheel sideways while shift is held.
		int steps = wheel.y == 0 ? -wheel.x : wheel.y;
		return PrefabPlacement.INSTANCE.onScroll(minecraft, steps) ? new Vector2i() : wheel;
	}
}
