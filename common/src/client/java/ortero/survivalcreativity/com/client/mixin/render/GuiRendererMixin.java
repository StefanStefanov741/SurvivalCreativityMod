package ortero.survivalcreativity.com.client.mixin.render;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;

import ortero.survivalcreativity.com.client.render.PrefabThumbnails;

@Mixin(GuiRenderer.class)
public abstract class GuiRendererMixin {
	@Shadow
	@Final
	private FeatureRenderDispatcher featureRenderDispatcher;

	/** The moment in a frame when the game itself draws 3D things for the screen into textures. */
	@Inject(method = "preparePictureInPicture()V", at = @At("HEAD"))
	private void survivalcreativity$renderThumbnails(CallbackInfo ci) {
		PrefabThumbnails.renderPending(featureRenderDispatcher);
	}
}
