package ortero.survivalcreativity.com.client.mixin.render;

import java.util.Map;
import java.util.function.Function;

import com.mojang.blaze3d.pipeline.RenderPipeline;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.TextureTransform;

@Mixin(RenderSetup.class)
public interface RenderSetupAccessor {
	/** Values are the package-private {@code TextureBinding}, see {@link TextureBindingAccessor}. */
	@Accessor("textures")
	Map<String, ?> survivalcreativity$getTextures();

	/** Null stands for drawing without "Improved Transparency"; the answer is null where that's not possible. */
	@Accessor("pipelineProvider")
	Function<OitStage, RenderPipeline> survivalcreativity$getPipelines();

	@Accessor("textureTransform")
	TextureTransform survivalcreativity$getTextureTransform();

	@Accessor("layeringTransform")
	LayeringTransform survivalcreativity$getLayeringTransform();
}
