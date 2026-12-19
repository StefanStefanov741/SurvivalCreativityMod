package ortero.survivalcreativity.com.client.mixin.render;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;

@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsExtractorInvoker {
	/** Draws any texture, not just ones from a resource pack. */
	@Invoker("innerBlit")
	void survivalcreativity$blit(
		GuiPipeline pipeline,
		GpuTextureView texture,
		GpuSampler sampler,
		int x0,
		int y0,
		int x1,
		int y1,
		float u0,
		float u1,
		float v0,
		float v1,
		int color
	);
}
