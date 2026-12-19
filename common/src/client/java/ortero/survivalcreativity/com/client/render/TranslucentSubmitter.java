package ortero.survivalcreativity.com.client.render;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.function.Consumer;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.feature.BlockModelFeatureRenderer;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.TextFeatureRenderer;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

import ortero.survivalcreativity.com.client.PlatformHelper;
import ortero.survivalcreativity.com.client.mixin.render.RenderSetupAccessor;
import ortero.survivalcreativity.com.client.mixin.render.RenderTypeAccessor;
import ortero.survivalcreativity.com.client.mixin.render.TextureBindingAccessor;

/**
 * Draws things the game only knows how to draw solid — entities, chests, signs — see-through.
 *
 * <p>They're first drawn into a scratch collector. Whatever arrives there is then handed on
 * with its opacity reduced and in a render type that blends, so this works for any renderer,
 * including those of other mods, without knowing about them.
 */
final class TranslucentSubmitter {
	/** How many of the target's orders one call may use, starting at the one given. */
	static final int ORDERS_USED = 6;

	private static final SubmitNodeStorage SCRATCH = new SubmitNodeStorage();
	private static final Map<RenderType, RenderType> BLENDING = new IdentityHashMap<>();

	private TranslucentSubmitter() {
	}

	/** Runs {@code drawing} and passes the result to {@code target} at {@code alpha} (0–255) opacity. */
	static void submit(SubmitNodeCollector target, int firstOrder, int alpha, Consumer<SubmitNodeCollector> drawing) {
		if (!(target.order(firstOrder) instanceof SubmitNodeCollection)) {
			// Another mod replaced the collector; solid is better than nothing.
			drawing.accept(target);
			return;
		}
		try {
			drawing.accept(SCRATCH);
			for (var entry : SCRATCH.getSubmitsPerOrder().int2ObjectEntrySet()) {
				int order = firstOrder + 2 * Math.clamp(entry.getIntKey(), 0, ORDERS_USED / 2 - 1);
				if (target.order(order) instanceof SubmitNodeCollection bodies
					&& target.order(order + 1) instanceof SubmitNodeCollection details) {
					forward(entry.getValue(), bodies, details, alpha);
				}
			}
		} finally {
			// Leftovers are shadows and the like, which a hologram doesn't have.
			SCRATCH.drainPhases(TranslucentSubmitter::discard);
		}
	}

	private static void discard(FeatureRenderPhase<?> phase) {
		phase.sortInto((node, ordered) -> {
		});
	}

	/** Details — items, pictures, writing — are drawn after the bodies they're on. */
	private static void forward(SubmitNodeCollection in, SubmitNodeCollection bodies, SubmitNodeCollection details, int alpha) {
		in.solid.sortInto((node, ordered) -> forwardFaded(node, bodies, details, alpha));
		in.translucentModels.sortInto((node, ordered) -> forwardFaded(node, bodies, details, alpha));
		in.translucentBlocksAndItems.sortInto((node, ordered) -> forwardFaded(node, bodies, details, alpha));
		in.translucentCustomGeometry.sortInto((node, ordered) -> forwardFaded(node, bodies, details, alpha));
		in.texts.sortInto((node, ordered) -> forwardFaded(node, bodies, details, alpha));
		in.nameTags.sortInto((node, ordered) -> details.nameTags.submit(node));
		in.shapeOutlines.sortInto((node, ordered) -> details.shapeOutlines.submit(node));
		in.outline.sortInto((node, ordered) -> details.outline.submit(node));
	}

	private static void forwardFaded(SubmitNode node, SubmitNodeCollection bodies, SubmitNodeCollection details, int alpha) {
		SubmitNode drawn = PlatformHelper.INSTANCE.unwrapSubmit(node);
		RenderType type = switch (drawn) {
			case ModelFeatureRenderer.Submit<?> model -> model.renderType();
			case BlockModelFeatureRenderer.Submit block -> block.renderType();
			case CustomFeatureRenderer.Submit custom -> custom.renderType();
			default -> null;
		};
		if (type != null && !isDrawable(blending(type))) {
			bodies.solid.submit(node);
			return;
		}
		switch (drawn) {
			case ModelFeatureRenderer.Submit<?> model -> bodies.translucentModels.submit(faded(model, alpha));
			case BlockModelFeatureRenderer.Submit block -> forwardBlockModel(block, bodies, alpha);
			case ItemFeatureRenderer.Submit item -> forwardItem(item, details, alpha);
			case CustomFeatureRenderer.Submit custom -> details.translucentCustomGeometry.submit(new CustomFeatureRenderer.Submit(
				custom.pose(),
				blending(custom.renderType()),
				(pose, consumer) -> custom.customGeometryRenderer().render(pose, new FadedVertexConsumer(consumer, alpha))));
			case TextFeatureRenderer.Submit text -> details.texts.submit(new TextFeatureRenderer.Submit(
				text.pose(), text.displayMode(), text.lightCoords(), faded(text.content(), alpha)));
			default -> bodies.solid.submit(node);
		}
	}

	/** Drawn by hand, because the game would leave see-through block models for last. */
	private static void forwardBlockModel(BlockModelFeatureRenderer.Submit block, SubmitNodeCollection out, int alpha) {
		out.translucentCustomGeometry.submit(new CustomFeatureRenderer.Submit(
			block.pose(), blending(block.renderType()), (pose, consumer) -> {
				QuadInstance instance = new QuadInstance();
				instance.setLightCoords(block.lightCoords());
				instance.setOverlayCoords(block.overlayCoords());
				for (BlockStateModelPart part : block.modelParts()) {
					for (Direction side : Direction.values()) {
						putQuads(pose, consumer, instance, part.getQuads(side), block.tintColor(), block.tintLayers(), alpha);
					}
					putQuads(pose, consumer, instance, part.getQuads(null), block.tintColor(), block.tintLayers(), alpha);
				}
			}));
	}

	private static void putQuads(
		PoseStack.Pose pose, VertexConsumer consumer, QuadInstance instance, List<BakedQuad> quads, int baseColor, int[] tintLayers, int alpha
	) {
		for (BakedQuad quad : quads) {
			int layer = quad.materialInfo().tintIndex();
			int color = layer >= 0 && layer < tintLayers.length ? ARGB.multiply(baseColor, tintLayers[layer]) : baseColor;
			instance.setColor(FadedVertexConsumer.fade(color, alpha));
			consumer.putBakedQuad(pose, quad, instance);
		}
	}

	private static <S> ModelFeatureRenderer.Submit<S> faded(ModelFeatureRenderer.Submit<S> model, int alpha) {
		return new ModelFeatureRenderer.Submit<>(
			blending(model.renderType()),
			model.pose(),
			model.model(),
			model.state(),
			model.lightCoords(),
			model.overlayCoords(),
			FadedVertexConsumer.fade(model.tintedColor(), alpha),
			model.uvMapping(),
			model.sheetedDecalPose());
	}

	private static TextFeatureRenderer.Content faded(TextFeatureRenderer.Content content, int alpha) {
		return content instanceof TextFeatureRenderer.Content.Text text
			? new TextFeatureRenderer.Content.Text(
				text.x(),
				text.y(),
				text.string(),
				text.dropShadow(),
				FadedVertexConsumer.fade(text.color(), alpha),
				FadedVertexConsumer.fade(text.backgroundColor(), alpha),
				FadedVertexConsumer.fade(text.outlineColor(), alpha))
			: content;
	}

	/** Item quads carry their own render type and mostly no colour, so they're drawn by hand. */
	private static void forwardItem(ItemFeatureRenderer.Submit item, SubmitNodeCollection out, int alpha) {
		Map<RenderType, List<BakedQuad>> quadsByType = new HashMap<>();
		for (BakedQuad quad : item.quads()) {
			RenderType type = quad.materialInfo().itemRenderType();
			Identifier texture = type.hasBlending() ? null : textureOf(type);
			quadsByType.computeIfAbsent(texture != null ? RenderTypes.itemTranslucent(texture) : type, key -> new ArrayList<>()).add(quad);
		}
		quadsByType.forEach((type, quads) -> out.translucentCustomGeometry.submit(
			new CustomFeatureRenderer.Submit(item.pose(), type, (pose, consumer) -> {
				QuadInstance instance = new QuadInstance();
				instance.setLightCoords(item.lightCoords());
				instance.setOverlayCoords(item.overlayCoords());
				putQuads(pose, consumer, instance, quads, 0xFFFFFFFF, item.tintLayers(), alpha);
			})));
	}

	/** The render type that looks the same but honours opacity. */
	private static RenderType blending(RenderType type) {
		return type.hasBlending() && isDrawable(type) ? type : BLENDING.computeIfAbsent(type, TranslucentSubmitter::findBlending);
	}

	/** With "Improved Transparency" on, the game refuses some types, and crashes if given one. */
	private static boolean isDrawable(RenderType type) {
		return !Minecraft.getInstance().gameRenderer.useImprovedTransparency()
			|| setup(type).survivalcreativity$getPipelines().apply(OitStage.values()[0]) != null;
	}

	private static RenderSetupAccessor setup(RenderType type) {
		return (RenderSetupAccessor) (Object) ((RenderTypeAccessor) type).survivalcreativity$getSetup();
	}

	private static RenderType findBlending(RenderType type) {
		Identifier texture = textureOf(type);
		if (type.format() == DefaultVertexFormat.BLOCK) {
			return RenderTypes.translucentMovingBlock();
		}
		if (type.format() != DefaultVertexFormat.ENTITY || texture == null) {
			return type;
		}
		return ((RenderTypeAccessor) type).survivalcreativity$getPipeline().isCull()
			? RenderTypes.entityTranslucentCull(texture)
			: RenderTypes.entityTranslucent(texture);
	}

	private static Identifier textureOf(RenderType type) {
		Object binding = setup(type).survivalcreativity$getTextures().get("Sampler0");
		return binding == null ? null : ((TextureBindingAccessor) binding).survivalcreativity$getLocation();
	}
}
