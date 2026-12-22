package ortero.survivalcreativity.com.client.render;

import com.mojang.blaze3d.vertex.CompactVectorArray;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import it.unimi.dsi.fastutil.floats.FloatArrayList;

import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import ortero.survivalcreativity.com.client.imagination.BlockChange;
import ortero.survivalcreativity.com.client.imagination.ImaginationFluids;

/**
 * Turns the changes of one section (16×16×16) of a hologram into what's drawn of them: see-through
 * block models, fluids, outlines, and red markers on blocks to break. Every way of drawing a
 * hologram goes through here, so they all look the same. Positions are relative to the section's
 * corner, so the geometry can be moved with the hologram.
 */
final class HologramSectionBuilder {
	private static final int[] NO_TINT_LAYERS = new int[0];

	/**
	 * Where the geometry goes: faces and outlines are drawn in different ways, so each goes its
	 * own way, and either may be left out.
	 */
	static final class Output {
		private final @Nullable VertexConsumer faces;
		private final @Nullable VertexConsumer lines;
		/** Applied to what's written; none when it's kept as it is. */
		private final PoseStack.@Nullable Pose pose;
		/** The middle of each face, to put them in order from the camera later. */
		private final @Nullable FloatArrayList centroids;

		private Output(@Nullable VertexConsumer faces, @Nullable VertexConsumer lines, PoseStack.@Nullable Pose pose, boolean centroids) {
			this.faces = faces;
			this.lines = lines;
			this.pose = pose;
			this.centroids = centroids ? new FloatArrayList() : null;
		}

		/** Into buffers kept as they are, with the middle of each face recorded. */
		static Output kept(VertexConsumer faces, VertexConsumer lines) {
			return new Output(faces, lines, null, true);
		}

		/** Only the faces, handed straight to the game. */
		static Output faces(VertexConsumer faces, PoseStack.Pose pose) {
			return new Output(faces, null, pose, false);
		}

		/** Only the outlines, handed straight to the game. */
		static Output lines(VertexConsumer lines, PoseStack.Pose pose) {
			return new Output(null, lines, pose, false);
		}

		/** Nothing: only which blocks have models of their own. */
		static Output none() {
			return new Output(null, null, null, false);
		}

		CompactVectorArray centroids() {
			FloatArrayList list = centroids == null ? new FloatArrayList() : centroids;
			CompactVectorArray array = new CompactVectorArray(list.size() / 3);
			for (int i = 0; i < array.size(); i++) {
				array.set(i, list.getFloat(3 * i), list.getFloat(3 * i + 1), list.getFloat(3 * i + 2));
			}
			return array;
		}

		private void vertex(float x, float y, float z, int color, float u, float v, float nx, float ny, float nz) {
			if (pose == null) {
				faces.addVertex(x, y, z, color, u, v, OverlayTexture.NO_OVERLAY, HologramStyle.FULL_BRIGHT, nx, ny, nz);
			} else {
				faces.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
					.setLight(HologramStyle.FULL_BRIGHT).setNormal(pose, nx, ny, nz);
			}
		}

		/** Records the middle of the quad whose first and third corners are given. */
		private void centroid(float x0, float y0, float z0, float x2, float y2, float z2) {
			if (centroids != null) {
				centroids.add((x0 + x2) / 2.0f);
				centroids.add((y0 + y2) / 2.0f);
				centroids.add((z0 + z2) / 2.0f);
			}
		}

		private void lineVertex(float x, float y, float z, int color, float nx, float ny, float nz, float width) {
			VertexConsumer vertex = pose == null ? lines.addVertex(x, y, z) : lines.addVertex(pose, x, y, z);
			if (pose == null) {
				vertex.setColor(color).setNormal(nx, ny, nz).setLineWidth(width);
			} else {
				vertex.setColor(color).setNormal(pose, nx, ny, nz).setLineWidth(width);
			}
		}
	}

	private final Minecraft client;
	private final ClientLevel level;
	private final HologramView view;
	/** Where in the world the section starts: geometry is written relative to it. */
	private final BlockPos worldOrigin;
	private final Output out;
	private final HologramBlockGetter hologramBlocks;
	private final BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();
	private final RandomSource random = RandomSource.create(0L);
	private final List<BlockStateModelPart> parts = new ArrayList<>();
	private final Map<BlockState, int[]> tints = new IdentityHashMap<>();
	private final Map<VoxelShape, float[]> edges = new IdentityHashMap<>();
	private final int tint = HologramStyle.blockTint();
	private final int ghostOutline = HologramStyle.ghostOutline();
	private final int breakOutline = HologramStyle.breakOutline();

	/** {@code worldOrigin}: where in the world the section starts. */
	HologramSectionBuilder(Minecraft client, ClientLevel level, HologramView view, BlockPos worldOrigin, Output out) {
		this.client = client;
		this.level = level;
		this.view = view;
		this.worldOrigin = worldOrigin;
		this.out = out;
		this.hologramBlocks = new HologramBlockGetter(level, view);
	}

	/**
	 * Adds the section's changes, given by their position in the hologram. Returns those with a
	 * model of their own (chests, signs, …), which are drawn besides, by their own renderer.
	 */
	List<Map.Entry<BlockPos, BlockChange>> addAll(List<Map.Entry<BlockPos, BlockChange>> changes) {
		List<Map.Entry<BlockPos, BlockChange>> models = new ArrayList<>();
		for (Map.Entry<BlockPos, BlockChange> entry : changes) {
			if (add(entry.getKey(), entry.getValue())) {
				models.add(entry);
			}
		}
		return models;
	}

	/** Adds the change at {@code local}; true if it has a model of its own to draw. */
	private boolean add(BlockPos local, BlockChange change) {
		BlockPos pos = view.inWorld(local);
		if (view.isSuppressed(pos) || !view.isInSlice(pos)) {
			return false;
		}
		BlockState real = level.getBlockState(pos);
		if (isChangeSatisfied(change, real)) {
			return false;
		}
		float x = pos.getX() - worldOrigin.getX();
		float y = pos.getY() - worldOrigin.getY();
		float z = pos.getZ() - worldOrigin.getZ();
		if (change.placement()) {
			if (isObstructedByOriginal(change, real)) {
				if (!view.hideBreaks()) {
					breakMarker(pos, real, x, y, z);
				}
				return false;
			}
			if (view.hidePlacements() || isHidden(pos, change.imaginedState())) {
				return false;
			}
			placement(pos, change.imaginedState(), x, y, z);
			return true;
		}
		if (!view.hideBreaks()) {
			breakMarker(pos, real, x, y, z);
		}
		return false;
	}

	/**
	 * A solid block with solid blocks all around can't be seen, nor its outline: drawing it
	 * only costs time. Built ones count, and so do shown hologram blocks.
	 */
	/** Placement done when the live block matches; break done when the spot is empty. */
	static boolean isChangeSatisfied(BlockChange change, BlockState real) {
		return change.placement() ? real.equals(change.imaginedState()) : real.isAir();
	}

	/**
	 * True when the live block is still the hologram's recorded original (and that original
	 * isn't already the desired placement). Only that preexisting block gets the red cue.
	 */
	private static boolean isObstructedByOriginal(BlockChange change, BlockState real) {
		BlockState original = change.originalState();
		return !original.isAir() && !real.isAir() && !real.equals(change.imaginedState()) && real.equals(original);
	}

	private boolean isHidden(BlockPos pos, BlockState state) {
		if (!state.isSolidRender()) {
			return false;
		}
		for (Direction direction : Direction.values()) {
			neighbour.setWithOffset(pos, direction);
			BlockState real = level.getBlockState(neighbour);
			if (real.isSolidRender()) {
				continue;
			}
			if (!real.isAir() || !isShownSolid(neighbour)) {
				return false;
			}
		}
		return true;
	}

	private boolean isShownSolid(BlockPos pos) {
		BlockChange change = view.change(pos);
		return change != null && change.placement() && change.imaginedState().isSolidRender()
			&& !view.isSuppressed(pos) && view.isInSlice(pos) && !view.hidePlacements();
	}

	private void placement(BlockPos pos, BlockState state, float x, float y, float z) {
		FluidState fluid = ImaginationFluids.asStill(state.getFluidState());
		if (!fluid.isEmpty() && out.faces != null) {
			fluid(pos, fluid, x, y, z);
		}
		VoxelShape shape = state.getShape(level, pos, CollisionContext.empty());
		if (!state.isAir() && (fluid.isEmpty() || !shape.isEmpty())) {
			solid(pos, state, shape, x, y, z);
		}
	}

	private void solid(BlockPos pos, BlockState state, VoxelShape shape, float x, float y, float z) {
		float ox = x + HologramStyle.GHOST_INSET;
		float oy = y + HologramStyle.GHOST_INSET;
		float oz = z + HologramStyle.GHOST_INSET;
		if (out.lines != null && !shape.isEmpty()) {
			outline(shape, ox, oy, oz, HologramStyle.GHOST_SCALE, ghostOutline, HologramStyle.GHOST_LINE_WIDTH);
		}
		if (out.faces == null) {
			return;
		}
		var model = client.getModelManager().getBlockStateModelSet().get(state);
		parts.clear();
		random.setSeed(pos.asLong());
		model.collectParts(random, parts);
		int[] tintLayers = tints.computeIfAbsent(state, s -> resolveTintLayers(s, pos));
		for (BlockStateModelPart part : parts) {
			for (Direction direction : Direction.values()) {
				neighbour.setWithOffset(pos, direction);
				// Only a real block that covers the face hides it, the way the game decides for its own;
				// grass, flowers, snow and the like don't.
				if (!Block.shouldRenderFace(state, level.getBlockState(neighbour), direction)) {
					continue;
				}
				for (BakedQuad quad : part.getQuads(direction)) {
					quad(quad, tintLayers, ox, oy, oz);
				}
			}
			for (BakedQuad quad : part.getQuads(null)) {
				quad(quad, tintLayers, ox, oy, oz);
			}
		}
	}

	/** Biome tints (grass, foliage, water), so holograms aren't grey; opaque, the hologram's own tint sets how see-through. */
	private int[] resolveTintLayers(BlockState state, BlockPos pos) {
		List<BlockTintSource> sources = client.getBlockColors().getTintSources(state);
		if (sources.isEmpty()) {
			return NO_TINT_LAYERS;
		}
		int[] layers = new int[sources.size()];
		for (int i = 0; i < sources.size(); i++) {
			layers[i] = ARGB.opaque(sources.get(i).colorInWorld(state, level, pos));
		}
		return layers;
	}

	private void quad(BakedQuad quad, int[] tintLayers, float ox, float oy, float oz) {
		int tintIndex = quad.materialInfo().tintIndex();
		int color = tintIndex != -1 && tintIndex < tintLayers.length ? ARGB.multiply(tint, tintLayers[tintIndex]) : tint;
		Vector3fc normal = quad.direction().getUnitVec3f();
		float scale = HologramStyle.GHOST_SCALE;
		for (int vertex = 0; vertex < 4; vertex++) {
			Vector3fc position = quad.position(vertex);
			long uv = quad.packedUV(vertex);
			out.vertex(ox + scale * position.x(), oy + scale * position.y(), oz + scale * position.z(), color,
				UVPair.unpackU(uv), UVPair.unpackV(uv),
				normal.x(), normal.y(), normal.z());
		}
		Vector3fc first = quad.position(0);
		Vector3fc third = quad.position(2);
		out.centroid(ox + scale * first.x(), oy + scale * first.y(), oz + scale * first.z(),
			ox + scale * third.x(), oy + scale * third.y(), oz + scale * third.z());
	}

	private void outline(VoxelShape shape, float ox, float oy, float oz, float scale, int color, float width) {
		float[] shapeEdges = edges.computeIfAbsent(shape, HologramSectionBuilder::edgesOf);
		for (int i = 0; i < shapeEdges.length; i += 6) {
			float x1 = shapeEdges[i];
			float y1 = shapeEdges[i + 1];
			float z1 = shapeEdges[i + 2];
			float x2 = shapeEdges[i + 3];
			float y2 = shapeEdges[i + 4];
			float z2 = shapeEdges[i + 5];
			float dx = x2 - x1;
			float dy = y2 - y1;
			float dz = z2 - z1;
			float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (length > 0) {
				dx /= length;
				dy /= length;
				dz /= length;
			}
			out.lineVertex(ox + scale * x1, oy + scale * y1, oz + scale * z1, color, dx, dy, dz, width);
			out.lineVertex(ox + scale * x2, oy + scale * y2, oz + scale * z2, color, dx, dy, dz, width);
		}
	}

	private static float[] edgesOf(VoxelShape shape) {
		FloatArrayList list = new FloatArrayList();
		shape.forAllEdges((x1, y1, z1, x2, y2, z2) -> {
			list.add((float) x1);
			list.add((float) y1);
			list.add((float) z1);
			list.add((float) x2);
			list.add((float) y2);
			list.add((float) z2);
		});
		return list.toFloatArray();
	}

	private void breakMarker(BlockPos pos, BlockState real, float x, float y, float z) {
		VoxelShape shape = real.getShape(level, pos, CollisionContext.empty());
		if (shape.isEmpty()) {
			return;
		}
		if (out.lines != null) {
			outline(shape, x, y, z, 1.0f, breakOutline, HologramStyle.BREAK_LINE_WIDTH);
		}
		if (out.faces == null) {
			return;
		}
		int wash = HologramStyle.breakWash();
		shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
			float fx0 = x + (float) x0;
			float fy0 = y + (float) y0;
			float fz0 = z + (float) z0;
			float fx1 = x + (float) x1;
			float fy1 = y + (float) y1;
			float fz1 = z + (float) z1;
			flat(fx0, fy1, fz0, fx1, fy1, fz0, fx1, fy1, fz1, fx0, fy1, fz1, wash, 0, 1, 0);
			flat(fx0, fy0, fz1, fx1, fy0, fz1, fx1, fy0, fz0, fx0, fy0, fz0, wash, 0, -1, 0);
			flat(fx0, fy1, fz0, fx0, fy1, fz1, fx0, fy0, fz1, fx0, fy0, fz0, wash, -1, 0, 0);
			flat(fx1, fy1, fz1, fx1, fy1, fz0, fx1, fy0, fz0, fx1, fy0, fz1, wash, 1, 0, 0);
			flat(fx0, fy1, fz1, fx1, fy1, fz1, fx1, fy0, fz1, fx0, fy0, fz1, wash, 0, 0, 1);
			flat(fx1, fy1, fz0, fx0, fy1, fz0, fx0, fy0, fz0, fx1, fy0, fz0, wash, 0, 0, -1);
		});
	}

	private void flat(float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
		float x3, float y3, float z3, int color, float nx, float ny, float nz) {
		out.vertex(x0, y0, z0, color, 0, 0, nx, ny, nz);
		out.vertex(x1, y1, z1, color, 1, 0, nx, ny, nz);
		out.vertex(x2, y2, z2, color, 1, 1, nx, ny, nz);
		out.vertex(x3, y3, z3, color, 0, 1, nx, ny, nz);
		out.centroid(x0, y0, z0, x2, y2, z2);
	}

	private void fluid(BlockPos pos, FluidState fluid, float x, float y, float z) {
		FluidModel model = client.getModelManager().getFluidStateModelSet().get(fluid);
		if (model == null || model.stillMaterial() == null || model.flowingMaterial() == null) {
			return;
		}
		TextureAtlasSprite still = model.stillMaterial().sprite();
		TextureAtlasSprite flowing = model.flowingMaterial().sprite();
		if (still == null || flowing == null) {
			return;
		}
		float h = Math.max(fluid.getOwnHeight(), HologramStyle.MIN_FLUID_HEIGHT);
		int color = HologramStyle.withOpacity(fluidTint(model, pos, fluid));
		float u0 = still.getU(0.0f);
		float u1 = still.getU(1.0f);
		float v0 = still.getV(0.0f);
		float v1 = still.getV(1.0f);
		float fu0 = flowing.getU(0.0f);
		float fu1 = flowing.getU(1.0f);
		float fv0 = flowing.getV(0.0f);
		float fv1 = flowing.getV(h);
		if (hologramBlocks.getFluidState(pos.above()).isEmpty()) {
			fluidQuad(x, y, z, 0, h, 0, 1, h, 0, 1, h, 1, 0, h, 1, u0, v0, u1, v0, u1, v1, u0, v1, color, 0, 1, 0);
		}
		if (shouldDrawFluidFace(pos, Direction.DOWN, fluid)) {
			fluidQuad(x, y, z, 0, 0, 1, 1, 0, 1, 1, 0, 0, 0, 0, 0, u0, v1, u1, v1, u1, v0, u0, v0, color, 0, -1, 0);
		}
		if (shouldDrawFluidFace(pos, Direction.NORTH, fluid)) {
			fluidQuad(x, y, z, 1, h, 0, 0, h, 0, 0, 0, 0, 1, 0, 0, fu0, fv0, fu1, fv0, fu1, fv1, fu0, fv1, color, 0, 0, -1);
		}
		if (shouldDrawFluidFace(pos, Direction.SOUTH, fluid)) {
			fluidQuad(x, y, z, 0, h, 1, 1, h, 1, 1, 0, 1, 0, 0, 1, fu0, fv0, fu1, fv0, fu1, fv1, fu0, fv1, color, 0, 0, 1);
		}
		if (shouldDrawFluidFace(pos, Direction.WEST, fluid)) {
			fluidQuad(x, y, z, 0, h, 0, 0, h, 1, 0, 0, 1, 0, 0, 0, fu0, fv0, fu1, fv0, fu1, fv1, fu0, fv1, color, -1, 0, 0);
		}
		if (shouldDrawFluidFace(pos, Direction.EAST, fluid)) {
			fluidQuad(x, y, z, 1, h, 1, 1, h, 0, 1, 0, 0, 1, 0, 1, fu0, fv0, fu1, fv0, fu1, fv1, fu0, fv1, color, 1, 0, 0);
		}
	}

	private void fluidQuad(float x, float y, float z,
		float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3,
		float u0, float v0, float u1, float v1, float u2, float v2, float u3, float v3, int color, float nx, float ny, float nz) {
		out.vertex(x + x0, y + y0, z + z0, color, u0, v0, nx, ny, nz);
		out.vertex(x + x1, y + y1, z + z1, color, u1, v1, nx, ny, nz);
		out.vertex(x + x2, y + y2, z + z2, color, u2, v2, nx, ny, nz);
		out.vertex(x + x3, y + y3, z + z3, color, u3, v3, nx, ny, nz);
		out.centroid(x + x0, y + y0, z + z0, x + x2, y + y2, z + z2);
	}

	private int fluidTint(FluidModel model, BlockPos pos, FluidState fluid) {
		var tintSource = model.tintSource();
		if (tintSource != null) {
			try {
				return tintSource.colorInWorld(fluid.createLegacyBlock(), level, pos);
			} catch (RuntimeException ignored) {
				// A tint that needs more than a hologram has: untinted, like lava.
			}
		}
		return fluid.is(FluidTags.WATER) ? BiomeColors.getAverageWaterColor(level, pos) : 0xFFFFFF;
	}

	private boolean shouldDrawFluidFace(BlockPos pos, Direction direction, FluidState self) {
		FluidState neighbour = hologramBlocks.getFluidState(pos.relative(direction));
		return neighbour.isEmpty() || neighbour.getType() != self.getType();
	}
}
