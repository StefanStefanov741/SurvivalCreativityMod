package ortero.survivalcreativity.com.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;

import ortero.survivalcreativity.com.client.prefab.PrefabHud;

/** Draws the prefab builder instructions on top of the regular HUD. */
@Mixin(Hud.class)
public abstract class HudMixin {
	@Inject(method = "extractRenderState", at = @At("RETURN"))
	private void survivalcreativity$prefabInstructions(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		PrefabHud.extract(graphics);
	}
}
