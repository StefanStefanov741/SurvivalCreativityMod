package ortero.survivalcreativity.com.client.render;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.PaintingRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.imagination.BlockChange;
import ortero.survivalcreativity.com.client.imagination.HologramSettings;
import ortero.survivalcreativity.com.client.imagination.Imagination;
import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.sandbox.Sandbox;

/**
 * Renders the hologram being previewed, or the prefab being placed: its blocks through
 * {@link HologramMeshes}, and its entities and block models (chests, signs, …) among them.
 */
public final class GhostBlockRenderer {
	private static final Logger LOGGER = SurvivalCreativityMod.LOGGER;
	static final double RENDER_DISTANCE = 96.0;
	private static final double RENDER_DISTANCE_SQ = RENDER_DISTANCE * RENDER_DISTANCE;

	/** Stand-ins for hologram blocks with their own renderer (chests, signs, …), for the shown hologram. */
	private static final Map<BlockChange, Optional<BlockEntity>> BLOCK_ENTITIES = new IdentityHashMap<>();
	private static @Nullable Imagination blockEntitiesOf;
	private static @Nullable ClientLevel blockEntitiesLevel;

	private GhostBlockRenderer() {
	}

	public static void renderHologramOverlays(SubmitNodeCollector collector, PoseStack poseStack, LevelRenderState levelState) {
		if (Sandbox.INSTANCE.isInside()) {
			// The hologram belongs to the real world; it waits there while the player is in a private one.
			return;
		}

		Minecraft client = Minecraft.getInstance();
		ClientLevel level = client.level;
		if (level == null) {
			return;
		}
		HologramView hologram = HologramView.current(client);
		if (hologram == null || hologram.imagination().isEmpty()) {
			HologramMeshes.clear();
			return;
		}

		CameraRenderState cameraState = levelState.cameraRenderState;
		Parts parts = new Parts(cameraState.pos);
		// The camera as seen from the hologram, whose blocks and entities stay where its positions say.
		Vec3 nearby = cameraState.pos.subtract(Vec3.atLowerCornerOf(hologram.offset()));
		if (HologramMeshes.isUsable()) {
			HologramMeshes.submit(client, level, hologram, cameraState, (pos, blockEntity) ->
				parts.addModel(Vec3.atCenterOf(pos), out -> submitGhostBlockEntity(out, poseStack, cameraState, pos, blockEntity)));
		}
		boolean meshes = HologramMeshes.isUsable();
		if (!meshes) {
			submitSections(client, level, hologram, collector, poseStack, cameraState, parts, nearby);
		}
		submitEntities(client, hologram, poseStack, cameraState, parts, nearby);
		parts.submit(collector, meshes ? poseStack : null);
	}

	static @Nullable BlockEntity blockEntity(ClientLevel level, Imagination overlay, BlockPos pos, BlockChange change) {
		if (blockEntitiesOf != overlay || blockEntitiesLevel != level) {
			BLOCK_ENTITIES.clear();
			blockEntitiesOf = overlay;
			blockEntitiesLevel = level;
		}
		return BLOCK_ENTITIES.computeIfAbsent(change, key -> Optional.ofNullable(
			BlockEntityModels.create(level, pos, change.imaginedState(), change.imaginedBlockEntity()))).orElse(null);
	}

	/** Lit like the hologram's blocks, which don't depend on the light where they stand. */
	static void lightFully(EntityRenderState renderState) {
		renderState.lightCoords = HologramStyle.FULL_BRIGHT;
		if (renderState instanceof PaintingRenderState painting) {
			Arrays.fill(painting.lightCoordsPerBlock, HologramStyle.FULL_BRIGHT);
		}
	}

	/**
	 * How the blocks are drawn when they can't be kept on the graphics card: each section near
	 * enough is built again every frame, straight into what the game draws.
	 */
	private static void submitSections(Minecraft client, ClientLevel level, HologramView hologram, SubmitNodeCollector collector,
		PoseStack poseStack, CameraRenderState cameraState, Parts parts, Vec3 nearby) {
		Vec3 camera = cameraState.pos;
		for (var section : HologramIndex.of(hologram.imagination()).sections().long2ObjectEntrySet()) {
			if (HologramIndex.distanceToSection(section.getLongKey(), nearby) > RENDER_DISTANCE) {
				continue;
			}
			List<Map.Entry<BlockPos, BlockChange>> changes = section.getValue();
			BlockPos origin = hologram.inWorld(SectionPos.of(section.getLongKey()).origin());
			var models = new HologramSectionBuilder(client, level, hologram, origin, HologramSectionBuilder.Output.none()).addAll(changes);
			for (Map.Entry<BlockPos, BlockChange> model : models) {
				BlockPos pos = hologram.inWorld(model.getKey());
				BlockEntity blockEntity = blockEntity(level, hologram.imagination(), pos, model.getValue());
				if (blockEntity != null) {
					parts.addModel(Vec3.atCenterOf(pos), out -> submitGhostBlockEntity(out, poseStack, cameraState, pos, blockEntity));
				}
			}
			parts.addBlocks(Vec3.atLowerCornerOf(origin).add(8, 8, 8), out ->
				submitSection(out, poseStack, camera, origin, RenderTypes.translucentMovingBlock(), (pose, consumer) ->
					new HologramSectionBuilder(client, level, hologram, origin, HologramSectionBuilder.Output.faces(consumer, pose)).addAll(changes)));
			// Outlines after everything else, as the game draws its own.
			submitSection(collector.order(Parts.LAST_ORDER), poseStack, camera, origin, HologramStyle.lines(), (pose, consumer) ->
				new HologramSectionBuilder(client, level, hologram, origin, HologramSectionBuilder.Output.lines(consumer, pose)).addAll(changes));
		}
	}

	private static void submitSection(OrderedSubmitNodeCollector collector, PoseStack poseStack, Vec3 camera, BlockPos origin,
		RenderType type, SubmitNodeCollector.CustomGeometryRenderer drawing) {
		poseStack.pushPose();
		poseStack.translate(origin.getX() - camera.x, origin.getY() - camera.y, origin.getZ() - camera.z);
		collector.submitCustomGeometry(poseStack, type, drawing);
		poseStack.popPose();
	}

	/**
	 * A hologram's blocks are a little smaller than real ones. A block's model and what its own
	 * renderer adds have to agree on that, or a sign's board covers its text.
	 */
	private static void submitGhostBlockEntity(SubmitNodeCollector collector, PoseStack poseStack, CameraRenderState cameraState,
		BlockPos pos, BlockEntity blockEntity) {
		Vec3 camera = cameraState.pos;
		poseStack.pushPose();
		poseStack.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
		poseStack.translate(HologramStyle.GHOST_INSET, HologramStyle.GHOST_INSET, HologramStyle.GHOST_INSET);
		poseStack.scale(HologramStyle.GHOST_SCALE, HologramStyle.GHOST_SCALE, HologramStyle.GHOST_SCALE);
		try {
			BlockEntityModels.submit(blockEntity, poseStack, collector, cameraState, camera);
		} catch (RuntimeException e) {
			LOGGER.debug("Failed to render hologram block entity {}", blockEntity.getBlockState(), e);
		}
		poseStack.popPose();
	}

	private static void submitEntities(Minecraft client, HologramView hologram, PoseStack poseStack,
		CameraRenderState cameraState, Parts parts, Vec3 nearby) {
		EntityRenderDispatcher dispatcher = client.getEntityRenderDispatcher();
		for (ImaginationManager.GhostEntity ghost : hologram.entities()) {
			Entity entity = ghost.entity();
			if (!hologram.isInSlice(entity.position())) {
				continue;
			}
			if (ghost.placement() ? hologram.hidePlacements() : hologram.hideBreaks()) {
				continue;
			}
			if (entity.distanceToSqr(nearby) > RENDER_DISTANCE_SQ) {
				continue;
			}
			parts.addModel(entity.getBoundingBox().getCenter().add(Vec3.atLowerCornerOf(hologram.offset())), out ->
				submitGhostEntity(dispatcher, out, poseStack, cameraState, nearby, ghost));
		}
	}

	private static void submitGhostEntity(EntityRenderDispatcher dispatcher, SubmitNodeCollector collector, PoseStack poseStack,
		CameraRenderState cameraState, Vec3 camera, ImaginationManager.GhostEntity ghost) {
		Entity entity = ghost.entity();
		try {
			EntityRenderState renderState = dispatcher.extractEntity(entity, 0.0f);
			renderState.outlineColor = ghost.placement() ? HologramStyle.ghostOutline() : HologramStyle.breakOutline();
			lightFully(renderState);
			dispatcher.submit(renderState, cameraState, renderState.x - camera.x, renderState.y - camera.y, renderState.z - camera.z,
				poseStack, collector);
		} catch (RuntimeException e) {
			LOGGER.debug("Failed to render hologram entity {}", entity.getType(), e);
		}
	}

	/**
	 * Everything of the hologram in view. See-through things only look right when drawn from
	 * back to front, and the game draws what it's given grouped by kind, in no fixed order: so
	 * they're put in groups by distance, each drawn in turn.
	 */
	private static final class Parts {
		private record Part(double distance, @Nullable Consumer<OrderedSubmitNodeCollector> blocks, @Nullable Consumer<SubmitNodeCollector> model) {
		}

		/** Orders in between keep what we draw apart from everything else in the world. */
		private static final int FIRST_ORDER = 10_000;
		private static final int MAX_GROUPS = 48;
		/** After every group. */
		static final int LAST_ORDER = orderOf(MAX_GROUPS);

		private final List<Part> parts = new ArrayList<>();
		private final Vec3 camera;

		private Parts(Vec3 camera) {
			this.camera = camera;
		}

		/** Blocks, drawn see-through to begin with. */
		private void addBlocks(Vec3 centre, Consumer<OrderedSubmitNodeCollector> drawing) {
			parts.add(new Part(centre.distanceToSqr(camera), drawing, null));
		}

		/** Anything the game would draw solid. */
		private void addModel(Vec3 centre, Consumer<SubmitNodeCollector> drawing) {
			parts.add(new Part(centre.distanceToSqr(camera), null, drawing));
		}

		/** With {@code meshes}, the blocks are on the graphics card, and only models were added here. */
		private void submit(SubmitNodeCollector collector, @Nullable PoseStack meshes) {
			parts.sort(Comparator.comparingDouble(Part::distance).reversed());
			int alpha = HologramSettings.opacityByte();
			if (meshes != null) {
				submitAmongMeshes(collector, meshes, alpha);
				return;
			}
			int group = 0;
			boolean groupHasModels = false;
			for (Part part : parts) {
				if (part.model() != null) {
					groupHasModels = true;
					TranslucentSubmitter.submit(collector, orderOf(group) + 1, alpha, part.model());
					continue;
				}
				// Within a group blocks come first, so blocks in front of a model start the next.
				if (groupHasModels && group < MAX_GROUPS - 1) {
					group++;
					groupHasModels = false;
				}
				part.blocks().accept(collector.order(orderOf(group)));
			}
		}

		/**
		 * The blocks are drawn in slices by distance, one before each group of models, so they're
		 * still drawn back to front together. The nearest models get a group each; if there are
		 * too many, the furthest share the first.
		 */
		private void submitAmongMeshes(SubmitNodeCollector collector, PoseStack poseStack, int alpha) {
			int groups = Math.min(parts.size(), MAX_GROUPS - 1);
			int sharing = parts.size() - groups;
			double[] furthest = new double[groups];
			for (int i = 0; i < parts.size(); i++) {
				Part part = parts.get(i);
				int group = Math.max(0, i - sharing);
				if (i == 0 || group > 0) {
					furthest[group] = part.distance();
				}
				TranslucentSubmitter.submit(collector, orderOf(group) + 1, alpha, part.model());
			}
			HologramMeshes.submitSlices(collector, poseStack, furthest, Parts::orderOf);
		}

		private static int orderOf(int group) {
			return FIRST_ORDER + group * (1 + TranslucentSubmitter.ORDERS_USED);
		}
	}
}
