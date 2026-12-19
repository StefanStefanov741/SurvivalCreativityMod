package ortero.survivalcreativity.com.client.render;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;

import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.imagination.EntityNbt;
import ortero.survivalcreativity.com.client.imagination.ImaginationFluids;
import ortero.survivalcreativity.com.client.mixin.render.GuiGraphicsExtractorInvoker;
import ortero.survivalcreativity.com.client.prefab.Prefab;

/**
 * Little pictures of prefabs, seen from above and to the right of where the player stands
 * when placing one: the front is on the left of the picture, the right side on the right.
 *
 * <p>Each is drawn once, with the game's own block and entity models, and kept as a texture.
 */
public final class PrefabThumbnails {
	/** Drawn this many times larger than shown, which smooths the edges. */
	private static final int SUPERSAMPLING = 2;
	private static final int MAX_KEPT = 48;
	/** Pictures per frame are limited by time, so a list of huge prefabs never freezes the game. */
	private static final long FRAME_BUDGET_MS = 8;
	private static final float FILL = 0.94F;
	private static final float PITCH = 30.0F;
	private static final float YAW = 135.0F;
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final int PICTURED_ENTITY_ID = Integer.MIN_VALUE;
	private static final int WATER_RGB = 0xFF3F76E4;
	/** The sides that face the viewer. */
	private static final Direction[] VISIBLE_SIDES = {Direction.UP, Direction.NORTH, Direction.WEST};

	private record Key(UUID prefab, long modifiedAt, int pixels) {
	}

	private static final class Thumbnail {
		/** Set until the picture has been drawn. */
		private @Nullable Prefab pending;
		private @Nullable GpuTexture texture;
		private @Nullable GpuTextureView view;

		private Thumbnail(Prefab prefab) {
			pending = prefab;
		}

		private void close() {
			if (view != null) {
				view.close();
				view = null;
			}
			if (texture != null) {
				texture.close();
				texture = null;
			}
		}
	}

	/** Least recently shown first. */
	private static final Map<Key, Thumbnail> THUMBNAILS = new LinkedHashMap<>(16, 0.75F, true);
	private static final SubmitNodeStorage SUBMITS = new SubmitNodeStorage();
	private static final Projection PROJECTION = new Projection();
	private static @Nullable ProjectionMatrixBuffer projectionBuffer;
	/** Replaced when resources are reloaded, after which every picture is out of date. */
	private static @Nullable Object modelsOfPictures;

	private PrefabThumbnails() {
	}

	/** Draws the prefab's picture. A new one takes a frame or so to appear. */
	public static void extract(GuiGraphicsExtractor graphics, Prefab prefab, int x, int y, int size) {
		Minecraft client = Minecraft.getInstance();
		Object models = client.getModelManager().getBlockStateModelSet();
		if (modelsOfPictures != models) {
			THUMBNAILS.values().forEach(Thumbnail::close);
			THUMBNAILS.clear();
			modelsOfPictures = models;
		}
		int pixels = Math.clamp((long) size * client.getWindow().getGuiScale() * SUPERSAMPLING, 16, 1024);
		Thumbnail thumbnail = THUMBNAILS.computeIfAbsent(
			new Key(prefab.id(), prefab.modifiedAt(), pixels), key -> new Thumbnail(prefab));
		if (thumbnail.view == null) {
			return;
		}
		// Textures drawn to are upside down compared to ones loaded from files.
		((GuiGraphicsExtractorInvoker) graphics).survivalcreativity$blit(
			GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA,
			thumbnail.view,
			RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR),
			x, y, x + size, y + size,
			0.0F, 1.0F, 1.0F, 0.0F,
			0xFFFFFFFF);
	}

	/** Draws the pictures asked for by {@link #extract}. */
	public static void renderPending(FeatureRenderDispatcher features) {
		if (THUMBNAILS.isEmpty()) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.level == null) {
			return;
		}
		long deadline = Util.getMillis() + FRAME_BUDGET_MS;
		boolean rendered = false;
		for (Map.Entry<Key, Thumbnail> entry : THUMBNAILS.entrySet()) {
			Thumbnail thumbnail = entry.getValue();
			Prefab prefab = thumbnail.pending;
			if (prefab == null) {
				continue;
			}
			if (rendered && Util.getMillis() >= deadline) {
				break;
			}
			rendered = true;
			thumbnail.pending = null;
			try {
				render(client, features, client.level, prefab, thumbnail, entry.getKey().pixels());
			} catch (RuntimeException e) {
				SurvivalCreativityMod.LOGGER.warn("Couldn't draw a picture of prefab \"{}\"", prefab.name(), e);
				thumbnail.close();
				SUBMITS.drainPhases(phase -> phase.sortInto((node, ordered) -> {
				}));
			}
		}
		if (rendered) {
			client.gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_3D);
			evictOld();
		}
	}

	private static void evictOld() {
		Iterator<Thumbnail> oldest = THUMBNAILS.values().iterator();
		for (int excess = THUMBNAILS.size() - MAX_KEPT; excess > 0; excess--) {
			oldest.next().close();
			oldest.remove();
		}
	}

	private static void render(
		Minecraft client,
		FeatureRenderDispatcher features,
		Level level,
		Prefab prefab,
		Thumbnail thumbnail,
		int pixels
	) {
		GpuDevice device = RenderSystem.getDevice();
		thumbnail.texture = device.createTexture(() -> "Prefab thumbnail",
			GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
			GpuFormat.RGBA8_UNORM, pixels, pixels, 1, 1);
		thumbnail.view = device.createTextureView(thumbnail.texture);
		if (projectionBuffer == null) {
			projectionBuffer = new ProjectionMatrixBuffer("Prefab thumbnail");
		}

		submitScene(client, level, prefab, fittingPose(prefab, pixels));

		try (
			GpuTexture depth = device.createTexture(() -> "Prefab thumbnail depth",
				GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST,
				GpuFormat.D32_FLOAT, pixels, pixels, 1, 1);
			GpuTextureView depthView = device.createTextureView(depth)
		) {
			device.createCommandEncoder().clearColorAndDepthTextures(thumbnail.texture, GuiRenderer.CLEAR_COLOR, depth, 0.0);
			float range = 2.0F * pixels;
			PROJECTION.setupOrtho(-range, range, pixels, pixels, true);
			RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(PROJECTION), ProjectionType.ORTHOGRAPHIC);
			client.gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_3D);
			Matrix4fStack modelView = RenderSystem.getModelViewStack();
			modelView.pushMatrix();
			modelView.identity();
			try (
				FeatureRenderDispatcher.PreparedFrame frame = features.prepareFrame(SUBMITS);
				RenderPass pass = device.createCommandEncoder().createRenderPass(
					() -> "Prefab thumbnail", RenderPassLayouts.COLOR_DEPTH, thumbnail.view, depthView)
			) {
				RenderSystem.bindDefaultUniforms(pass);
				FeatureRenderDispatcher.renderAllFeatures(pass, frame);
			} finally {
				modelView.popMatrix();
			}
		}
	}

	/** Turns the build toward the viewer, and scales and centres it to fill the picture. */
	private static PoseStack fittingPose(Prefab prefab, int pixels) {
		Matrix4f view = new Matrix4f()
			.rotateX((float) Math.toRadians(PITCH))
			.rotateY((float) Math.toRadians(YAW));
		float minX = Float.MAX_VALUE;
		float minY = Float.MAX_VALUE;
		float minZ = Float.MAX_VALUE;
		float maxX = -Float.MAX_VALUE;
		float maxY = -Float.MAX_VALUE;
		float maxZ = -Float.MAX_VALUE;
		Vector3f point = new Vector3f();
		List<Vec3> centres = new ArrayList<>(prefab.blocks().size() + prefab.entities().size());
		prefab.blocks().keySet().forEach(pos -> centres.add(Vec3.atCenterOf(pos)));
		for (CompoundTag entity : prefab.entities()) {
			entity.read("Pos", Vec3.CODEC).ifPresent(centres::add);
		}
		for (Vec3 centre : centres) {
			view.transformPosition((float) centre.x, (float) centre.y, (float) centre.z, point);
			minX = Math.min(minX, point.x);
			minY = Math.min(minY, point.y);
			minZ = Math.min(minZ, point.z);
			maxX = Math.max(maxX, point.x);
			maxY = Math.max(maxY, point.y);
			maxZ = Math.max(maxZ, point.z);
		}
		// How far a block's corners reach from its centre, as seen from here.
		float halfWidth = (float) (Math.sqrt(2.0) / 2.0);
		float halfHeight = (float) (Math.cos(Math.toRadians(PITCH)) / 2.0 + Math.sin(Math.toRadians(PITCH)) * Math.sqrt(2.0) / 2.0);
		float extent = Math.max(maxX - minX + 2.0F * halfWidth, maxY - minY + 2.0F * halfHeight);
		float scale = pixels * FILL / extent;

		PoseStack poseStack = new PoseStack();
		poseStack.translate(pixels / 2.0F, pixels / 2.0F, 0.0F);
		// Down is positive on screen, up is in the world.
		poseStack.scale(scale, -scale, scale);
		poseStack.translate(-(minX + maxX) / 2.0F, -(minY + maxY) / 2.0F, -(minZ + maxZ) / 2.0F);
		poseStack.rotateDegrees(Axis.XP, PITCH);
		poseStack.rotateDegrees(Axis.YP, YAW);
		return poseStack;
	}

	private static void submitScene(Minecraft client, Level level, Prefab prefab, PoseStack poseStack) {
		Map<BlockPos, Prefab.PrefabBlock> blocks = prefab.blocks();
		List<Map.Entry<BlockPos, BlockState>> visible = new ArrayList<>();
		CameraRenderState camera = new CameraRenderState();

		for (Map.Entry<BlockPos, Prefab.PrefabBlock> entry : blocks.entrySet()) {
			BlockPos pos = entry.getKey();
			BlockState state = entry.getValue().state();
			if (isBuried(blocks, pos)) {
				continue;
			}
			visible.add(Map.entry(pos, state));
			BlockEntity blockEntity = BlockEntityModels.create(level, pos, state, entry.getValue().blockEntity());
			if (blockEntity != null) {
				submitPart(poseStack, state, pose -> {
					pose.translate(pos.getX(), pos.getY(), pos.getZ());
					BlockEntityModels.submit(blockEntity, pose, SUBMITS, camera, Vec3.ZERO);
				});
			}
		}
		submitBlocks(client, blocks, visible, poseStack);

		EntityRenderDispatcher dispatcher = client.getEntityRenderDispatcher();
		for (CompoundTag data : prefab.entities()) {
			Entity entity = EntityNbt.load(level, data);
			if (entity == null) {
				continue;
			}
			// Never joins a world, where it would get one; renderers insist on it.
			entity.setId(PICTURED_ENTITY_ID);
			EntityNbt.freezeForHologram(entity);
			submitPart(poseStack, entity.getType(), pose -> {
				EntityRenderState state = dispatcher.extractEntity(entity, 0.0F);
				GhostBlockRenderer.lightFully(state);
				state.nameTag = null;
				state.shadowPieces.clear();
				dispatcher.submit(state, camera, state.x, state.y, state.z, pose, SUBMITS);
			});
		}
	}

	/** If one thing can't be drawn, the picture does without it. */
	private static void submitPart(PoseStack poseStack, Object what, Consumer<PoseStack> drawing) {
		PoseStack own = new PoseStack();
		own.last().set(poseStack.last());
		try {
			drawing.accept(own);
		} catch (RuntimeException e) {
			SurvivalCreativityMod.LOGGER.debug("Left {} out of a prefab picture", what, e);
		}
	}

	/** Covered on every side that faces the viewer. */
	private static boolean isBuried(Map<BlockPos, Prefab.PrefabBlock> blocks, BlockPos pos) {
		for (Direction side : VISIBLE_SIDES) {
			Prefab.PrefabBlock neighbor = blocks.get(pos.relative(side));
			if (neighbor == null || !neighbor.state().isSolidRender()) {
				return false;
			}
		}
		return true;
	}

	private record PlacedQuad(BlockPos pos, BakedQuad quad, int color) {
	}

	private static void submitBlocks(
		Minecraft client,
		Map<BlockPos, Prefab.PrefabBlock> blocks,
		List<Map.Entry<BlockPos, BlockState>> visible,
		PoseStack poseStack
	) {
		Map<ChunkSectionLayer, List<PlacedQuad>> quads = new EnumMap<>(ChunkSectionLayer.class);
		Map<BlockPos, FluidState> fluids = new LinkedHashMap<>();
		List<BlockStateModelPart> parts = new ArrayList<>();
		for (Map.Entry<BlockPos, BlockState> entry : visible) {
			BlockPos pos = entry.getKey();
			BlockState state = entry.getValue();
			FluidState fluid = ImaginationFluids.asStill(state.getFluidState());
			if (!fluid.isEmpty()) {
				fluids.put(pos, fluid);
			}
			parts.clear();
			client.getModelManager().getBlockStateModelSet().get(state).collectParts(RandomSource.create(state.getSeed(pos)), parts);
			if (parts.isEmpty()) {
				continue;
			}
			int[] tints = tints(client, state);
			for (Direction side : VISIBLE_SIDES) {
				if (Block.shouldRenderFace(state, stateAt(blocks, pos.relative(side)), side)) {
					parts.forEach(part -> addQuads(quads, pos, part.getQuads(side), tints));
				}
			}
			parts.forEach(part -> addQuads(quads, pos, part.getQuads(null), tints));
		}

		quads.forEach((layer, placed) -> SUBMITS.submitCustomGeometry(poseStack, renderType(layer), (pose, consumer) -> {
			PoseStack blockPose = new PoseStack();
			blockPose.last().set(pose);
			QuadInstance instance = new QuadInstance();
			instance.setLightCoords(FULL_BRIGHT);
			instance.setOverlayCoords(OverlayTexture.NO_OVERLAY);
			for (PlacedQuad quad : placed) {
				blockPose.pushPose();
				blockPose.translate(quad.pos().getX(), quad.pos().getY(), quad.pos().getZ());
				instance.setColor(quad.color());
				consumer.putBakedQuad(blockPose.last(), quad.quad(), instance);
				blockPose.popPose();
			}
		}));

		fluids.forEach((pos, fluid) -> submitFluid(client, blocks, pos, fluid, poseStack));
	}

	private static void addQuads(Map<ChunkSectionLayer, List<PlacedQuad>> quads, BlockPos pos, List<BakedQuad> added, int[] tints) {
		for (BakedQuad quad : added) {
			BakedQuad.MaterialInfo material = quad.materialInfo();
			int tint = material.tintIndex() >= 0 && material.tintIndex() < tints.length ? tints[material.tintIndex()] : 0xFFFFFFFF;
			Direction shadeAs = material.shadeDirectionOverride() != null ? material.shadeDirectionOverride() : quad.direction();
			quads.computeIfAbsent(material.layer(), layer -> new ArrayList<>())
				.add(new PlacedQuad(pos, quad, ARGB.scaleRGB(tint, shade(shadeAs))));
		}
	}

	/** The same shading the world uses to tell sides apart. */
	private static float shade(Direction side) {
		return switch (side) {
			case UP -> 1.0F;
			case DOWN -> 0.5F;
			case NORTH, SOUTH -> 0.8F;
			case WEST, EAST -> 0.6F;
		};
	}

	private static RenderType renderType(ChunkSectionLayer layer) {
		return switch (layer) {
			case SOLID -> RenderTypes.solidMovingBlock();
			case CUTOUT -> RenderTypes.cutoutMovingBlock();
			case TRANSLUCENT -> RenderTypes.translucentMovingBlock();
		};
	}

	private static BlockState stateAt(Map<BlockPos, Prefab.PrefabBlock> blocks, BlockPos pos) {
		Prefab.PrefabBlock block = blocks.get(pos);
		return block == null ? Blocks.AIR.defaultBlockState() : block.state();
	}

	/** The colours grass, leaves, … have as items, so a picture doesn't depend on where it's looked at. */
	private static int[] tints(Minecraft client, BlockState state) {
		List<BlockTintSource> sources = client.getBlockColors().getTintSources(state);
		int[] tints = new int[sources.size()];
		for (int i = 0; i < tints.length; i++) {
			tints[i] = ARGB.opaque(sources.get(i).color(state));
		}
		return tints;
	}

	private static void submitFluid(
		Minecraft client,
		Map<BlockPos, Prefab.PrefabBlock> blocks,
		BlockPos pos,
		FluidState fluid,
		PoseStack poseStack
	) {
		FluidModel model = client.getModelManager().getFluidStateModelSet().get(fluid);
		int tint = fluid.is(FluidTags.WATER) ? WATER_RGB : 0xFFFFFFFF;
		boolean covered = hasFluid(blocks, pos.above(), fluid);
		float height = covered ? 1.0F : Math.max(fluid.getOwnHeight(), 0.8888889F);
		List<Direction> sides = new ArrayList<>(VISIBLE_SIDES.length);
		for (Direction side : VISIBLE_SIDES) {
			BlockPos neighbor = pos.relative(side);
			if (!hasFluid(blocks, neighbor, fluid) && (side == Direction.UP || !stateAt(blocks, neighbor).isSolidRender())) {
				sides.add(side);
			}
		}
		if (sides.isEmpty()) {
			return;
		}
		poseStack.pushPose();
		poseStack.translate(pos.getX(), pos.getY(), pos.getZ());
		SUBMITS.submitCustomGeometry(poseStack, renderType(model.layer()), (pose, consumer) -> {
			for (Direction side : sides) {
				putFluidSide(pose, consumer, side, height, ARGB.scaleRGB(tint, shade(side)),
					side == Direction.UP ? model.stillMaterial().sprite() : model.flowingMaterial().sprite());
			}
		});
		poseStack.popPose();
	}

	private static boolean hasFluid(Map<BlockPos, Prefab.PrefabBlock> blocks, BlockPos pos, FluidState fluid) {
		return ImaginationFluids.asStill(stateAt(blocks, pos).getFluidState()).getType() == fluid.getType();
	}

	private static void putFluidSide(
		PoseStack.Pose pose, VertexConsumer consumer, Direction side, float height, int color, TextureAtlasSprite sprite
	) {
		// Corners in the order they appear going round the side, seen from outside.
		float[][] corners = switch (side) {
			case UP -> new float[][] {{0, height, 0}, {0, height, 1}, {1, height, 1}, {1, height, 0}};
			case NORTH -> new float[][] {{1, height, 0}, {1, 0, 0}, {0, 0, 0}, {0, height, 0}};
			case WEST -> new float[][] {{0, height, 0}, {0, 0, 0}, {0, 0, 1}, {0, height, 1}};
			default -> throw new IllegalArgumentException("Not a visible side: " + side);
		};
		// Flowing textures show twice the area still ones do.
		float size = side == Direction.UP ? 1.0F : 0.5F;
		float[][] uvs = {{0, 0}, {0, size}, {size, size}, {size, 0}};
		for (int i = 0; i < corners.length; i++) {
			consumer.addVertex(pose, corners[i][0], corners[i][1], corners[i][2])
				.setColor(color)
				.setUv(sprite.getU(uvs[i][0]), sprite.getV(uvs[i][1]))
				.setLight(FULL_BRIGHT)
				.setNormal(pose, side.getStepX(), side.getStepY(), side.getStepZ());
		}
	}
}
