package ortero.survivalcreativity.com.client.mixin.render;

import java.util.List;

import com.mojang.renderpearl.api.commands.RenderPass;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.oit.OitStage;

import ortero.survivalcreativity.com.client.render.HologramMeshes;

/**
 * Draws the hologram's sections kept on the graphics card where the frame's list of things to
 * draw has its marker, so they're drawn in the same pass, order and way of handling
 * see-through things as everything else.
 */
@Mixin(RenderTypeFeatureRenderer.class)
public abstract class RenderTypeFeatureRendererMixin {
	/** The slice of the hologram marked in this group, or -1. */
	private static int survivalcreativity$slice(Object renderer, List<?> submits) {
		if (!(renderer instanceof CustomFeatureRenderer)) {
			return -1;
		}
		for (Object submit : submits) {
			if (submit instanceof CustomFeatureRenderer.Submit custom) {
				int slice = HologramMeshes.sliceOf(custom.customGeometryRenderer());
				if (slice >= 0) {
					return slice;
				}
			}
		}
		return -1;
	}

	@Inject(method = "prepareGroup", at = @At("HEAD"))
	private void survivalcreativity$prepareHologram(FeatureFrameContext context, List<?> submits, boolean strictlyOrdered, CallbackInfo ci) {
		if (survivalcreativity$slice(this, submits) >= 0) {
			HologramMeshes.prepare();
		}
	}

	@Inject(method = "executeGroup", at = @At("TAIL"))
	private void survivalcreativity$drawHologram(FeatureFrameContext context, @Nullable OitStage stage, RenderPass renderPass,
		int groupIndex, List<?> submits, boolean strictlyOrdered, CallbackInfo ci) {
		int slice = survivalcreativity$slice(this, submits);
		if (slice >= 0) {
			HologramMeshes.draw(renderPass, stage, slice);
		}
	}
}
