package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

/** Entering a private world looks like joining another one; says that the real one isn't left. */
@Mixin(LevelLoadingScreen.class)
public abstract class LevelLoadingScreenMixin extends Screen {
	private LevelLoadingScreenMixin(Component title) {
		super(title);
	}

	@ModifyExpressionValue(method = "extractRenderState", at = @At(
		value = "FIELD",
		target = "Lnet/minecraft/client/gui/screens/LevelLoadingScreen;DOWNLOADING_TERRAIN_TEXT:Lnet/minecraft/network/chat/Component;"
	))
	private Component survivalcreativity$namePrivateWorld(Component original) {
		return Sandbox.INSTANCE.isInside()
			? Component.translatable("screen.survivalcreativitymod.private_world_loading")
			: original;
	}

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void survivalcreativity$reassure(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		Component reassurance = Sandbox.INSTANCE.isInside() ? Sandbox.INSTANCE.reassurance() : null;
		if (reassurance != null) {
			graphics.centeredText(font, reassurance, width / 2, height - 30, 0xFF80D080);
		}
	}
}
