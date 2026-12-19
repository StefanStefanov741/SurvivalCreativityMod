package ortero.survivalcreativity.com.client.mixin.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;

@Mixin(RenderType.class)
public interface RenderTypeAccessor {
	@Accessor("state")
	RenderSetup survivalcreativity$getSetup();

	@Accessor("nonOitPipeline")
	RenderPipeline survivalcreativity$getPipeline();
}
