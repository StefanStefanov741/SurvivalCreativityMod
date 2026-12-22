package ortero.survivalcreativity.com.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.CompactVectorArray;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.IntUnaryOperator;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.imagination.BlockChange;
import ortero.survivalcreativity.com.client.imagination.HologramSettings;
import ortero.survivalcreativity.com.client.imagination.Imagination;
import ortero.survivalcreativity.com.client.mixin.render.RenderSetupAccessor;
import ortero.survivalcreativity.com.client.mixin.render.RenderTypeAccessor;

/**
 * The hologram's blocks, kept on the graphics card a section (16×16×16) at a time, the way the
 * game keeps its own terrain. Drawing them is then nearly free, however large the hologram:
 * only a section whose blocks or real surroundings changed is built again, a few each frame,
 * nearest first, while the others keep being drawn as they were.
 *
 * <p>The game is told where in the frame to draw them by markers in its list of things to
 * draw, which {@code RenderTypeFeatureRendererMixin} finds again when the frame is drawn: one
 * per slice by distance, between the see-through models (chests, paintings, …), so models and
 * blocks are still drawn back to front together. If that never happens, because another mod draws the frame some other way, the hologram goes
 * back to being drawn block by block, as before.
 */
public final class HologramMeshes {
	private static final Logger LOGGER = SurvivalCreativityMod.LOGGER;
	/** Sections a little out of sight are kept, so turning around doesn't build them again. */
	private static final double KEEP_DISTANCE = GhostBlockRenderer.RENDER_DISTANCE + 48.0;
	private static final long BUILD_NANOS_PER_FRAME = 4_000_000L;
	/** With nothing shown yet, a little more, so a hologram appears in one go where it can. */
	private static final long FIRST_BUILD_NANOS = 40_000_000L;
	private static final long SORT_NANOS_PER_FRAME = 2_000_000L;
	/** Frames with the marker submitted but never drawn before giving up on this way of drawing. */
	private static final int UNDRAWN_FRAMES_TO_GIVE_UP = 5;
	/** Frames a hologram that was set in place or picked up keeps being shown while the new one is built. */
	private static final int HANDOVER_FRAMES = 60;

	/** Writes nothing: it only marks where in the frame a slice of the hologram is drawn. */
	private record Slice(int index) implements SubmitNodeCollector.CustomGeometryRenderer {
		@Override
		public void render(PoseStack.Pose pose, VertexConsumer buffer) {
		}
	}

	private static final List<Slice> SLICES = new ArrayList<>();

	private static @Nullable MeshSet current;
	private static @Nullable MeshSet leaving;
	private static int leavingFrames;
	private static boolean givenUp;
	private static int undrawnFrames;
	private static boolean markerDrawn = true;

	/** This frame's sections to draw, far to near, as {@link #prepare()} left them for {@link #draw}. */
	private static final List<Visible> VISIBLE = new ArrayList<>();
	private static final List<Prepared> PREPARED = new ArrayList<>();
	private static Vec3 camera = Vec3.ZERO;
	/**
	 * Squared distances from the camera, far to near, of the furthest model of each group: slice
	 * {@code s} is what's nearer than group {@code s - 1} and further than group {@code s}.
	 */
	private static double[] thresholds = new double[0];
	private static int preparedSlices = 1;
	private static boolean preparedThisFrame;

	private static @Nullable ByteBufferBuilder faceBytes;
	private static @Nullable ByteBufferBuilder lineBytes;
	private static @Nullable ByteBufferBuilder indexBytes;

	private HologramMeshes() {
	}

	// —— One hologram's sections ——

	private static final class Section {
		final long key;
		final BlockPos origin;
		@Nullable GpuBuffer faces;
		int faceIndexCount;
		final Order faceOrder = new Order();
		@Nullable GpuBuffer lines;
		int lineIndexCount;
		/** Changes with a model of their own (chests, signs, …), drawn by its own renderer each frame. */
		List<Map.Entry<BlockPos, BlockChange>> models = List.of();
		boolean dirty = true;

		Section(long key) {
			this.key = key;
			this.origin = SectionPos.of(key).origin();
		}

		boolean isEmpty() {
			return faces == null && lines == null && models.isEmpty();
		}

		void close() {
			if (faces != null) {
				faces.close();
				faces = null;
			}
			faceOrder.close();
			if (lines != null) {
				lines.close();
				lines = null;
			}
		}
	}

	/** A section's faces, in order from the camera, far to near. */
	private static final class Order {
		@Nullable CompactVectorArray centroids;
		IndexType indexType = IndexType.SHORT;
		@Nullable GpuBuffer indices;
		int @Nullable [] quads;
		/** The camera's block, seen from the section, when they were last put in order. */
		long sortedFor = Long.MIN_VALUE;

		boolean isSorted() {
			return indices != null && quads != null;
		}

		void close() {
			if (indices != null) {
				indices.close();
				indices = null;
			}
			quads = null;
			centroids = null;
			sortedFor = Long.MIN_VALUE;
		}
	}

	private static final class MeshSet {
		final Imagination hologram;
		final ClientLevel level;
		HologramIndex index;
		BlockPos offset;
		boolean placing;
		int settings;
		final Long2ObjectMap<Section> sections = new Long2ObjectOpenHashMap<>();

		MeshSet(HologramView view, ClientLevel level, int settings) {
			this.hologram = view.imagination();
			this.level = level;
			this.index = HologramIndex.of(hologram);
			this.offset = view.offset();
			this.placing = view.placing();
			this.settings = settings;
		}

		boolean isFor(HologramView view, ClientLevel level) {
			return hologram == view.imagination() && this.level == level;
		}

		void markAllDirty() {
			for (Section section : sections.values()) {
				section.dirty = true;
			}
		}

		void close() {
			for (Section section : sections.values()) {
				section.close();
			}
			sections.clear();
		}
	}

	private record Visible(MeshSet set, Section section) {
	}

	private record Prepared(Section section, @Nullable PreparedRenderType faces, @Nullable PreparedRenderType lines,
		int @Nullable [] faceCuts) {
	}

	// —— Each frame, while the game collects what to draw ——

	/** Whether the hologram is drawn this way; if not, the caller draws it block by block. */
	public static boolean isUsable() {
		return !givenUp;
	}

	/**
	 * Brings the sections near the camera up to date, a few at a time, and marks the spot in the
	 * frame where they're drawn. Models (chests, signs, …) of the sections in view go to {@code models}.
	 */
	static void submit(Minecraft client, ClientLevel level, HologramView view, CameraRenderState cameraState,
		BiConsumer<BlockPos, BlockEntity> models) {
		if (!markerDrawn && ++undrawnFrames >= UNDRAWN_FRAMES_TO_GIVE_UP) {
			LOGGER.warn("Holograms aren't drawn from the graphics card here (another mod draws the frame?); drawing them block by block.");
			giveUp();
			return;
		}
		markerDrawn = false;
		preparedThisFrame = false;
		camera = cameraState.pos;
		int settings = settingsKey();
		MeshSet set = current;
		if (set == null || !set.isFor(view, level)) {
			if (set != null) {
				if (leaving != null) {
					leaving.close();
				}
				// Set in place or picked up: the same blocks in the same spot, shown until the new ones are built.
				boolean handover = set.placing != view.placing() && set.level == level;
				if (handover) {
					leaving = set;
					leavingFrames = HANDOVER_FRAMES;
				} else {
					set.close();
					leaving = null;
				}
			}
			set = new MeshSet(view, level, settings);
			current = set;
		}
		HologramIndex index = HologramIndex.of(set.hologram);
		if (index != set.index) {
			set.index = index;
			set.markAllDirty();
		}
		if (!set.offset.equals(view.offset()) || set.placing != view.placing() || set.settings != settings) {
			set.offset = view.offset();
			set.placing = view.placing();
			set.settings = settings;
			set.markAllDirty();
		}

		Vec3 nearby = camera.subtract(Vec3.atLowerCornerOf(set.offset));
		List<Section> toBuild = new ArrayList<>();
		List<Section> inView = new ArrayList<>();
		Long2ObjectMap<List<Map.Entry<BlockPos, BlockChange>>> entries = index.sections();
		for (var entry : entries.long2ObjectEntrySet()) {
			long key = entry.getLongKey();
			double distance = HologramIndex.distanceToSection(key, nearby);
			Section section = set.sections.get(key);
			if (distance > KEEP_DISTANCE) {
				if (section != null) {
					section.close();
					set.sections.remove(key);
				}
				continue;
			}
			if (distance > GhostBlockRenderer.RENDER_DISTANCE) {
				continue;
			}
			if (section == null) {
				section = new Section(key);
				set.sections.put(key, section);
			}
			if (section.dirty) {
				toBuild.add(section);
			}
			inView.add(section);
		}
		// Sections of changes no longer in the hologram.
		set.sections.long2ObjectEntrySet().removeIf(e -> {
			if (!entries.containsKey(e.getLongKey())) {
				e.getValue().close();
				return true;
			}
			return false;
		});

		boolean nothingYet = inView.stream().allMatch(Section::isEmpty);
		long deadline = System.nanoTime() + (nothingYet ? FIRST_BUILD_NANOS : BUILD_NANOS_PER_FRAME);
		toBuild.sort(Comparator.comparingDouble(section -> HologramIndex.distanceToSection(section.key, nearby)));
		try {
			for (Section section : toBuild) {
				build(client, level, view, set, section, entries.get(section.key));
				if (System.nanoTime() > deadline) {
					break;
				}
			}
		} catch (RuntimeException | LinkageError e) {
			LOGGER.error("Couldn't build a hologram section for the graphics card; drawing holograms block by block from now on.", e);
			giveUp();
			return;
		}

		VISIBLE.clear();
		boolean stillBuilding = toBuild.stream().anyMatch(section -> section.dirty);
		if (leaving != null) {
			if (!stillBuilding || --leavingFrames <= 0 || leaving.level != level) {
				leaving.close();
				leaving = null;
			} else {
				addVisible(leaving, new ArrayList<>(leaving.sections.values()));
			}
		}
		addVisible(set, inView);
		VISIBLE.sort(Comparator.comparingDouble((Visible v) -> HologramIndex.distanceToSection(v.section.key, camera.subtract(Vec3.atLowerCornerOf(v.set.offset)))).reversed());

		for (Section section : inView) {
			for (Map.Entry<BlockPos, BlockChange> model : section.models) {
				BlockPos pos = view.inWorld(model.getKey());
				BlockEntity blockEntity = GhostBlockRenderer.blockEntity(level, set.hologram, pos, model.getValue());
				if (blockEntity != null) {
					models.accept(pos, blockEntity);
				}
			}
		}
		if (VISIBLE.isEmpty()) {
			markerDrawn = true;
		}
	}

	/**
	 * Marks where in the frame the sections are drawn, after {@link #submit}: in slices by
	 * distance, one before each group of models, given by the squared distance of its furthest
	 * model, far to near. Slices that no section reaches into are left out, but for the last,
	 * after every model, which also draws all outlines, as the game draws them after the rest.
	 */
	static void submitSlices(SubmitNodeCollector collector, PoseStack poseStack, double[] groups, IntUnaryOperator orderOfSlice) {
		thresholds = groups;
		if (VISIBLE.isEmpty()) {
			return;
		}
		boolean[] used = new boolean[groups.length + 1];
		used[groups.length] = true;
		for (Visible visible : VISIBLE) {
			double[] range = squaredDistances(visible);
			for (int s = 0; s <= groups.length; s++) {
				double furthest = s == 0 ? Double.POSITIVE_INFINITY : groups[s - 1];
				double nearest = s == groups.length ? Double.NEGATIVE_INFINITY : groups[s];
				used[s] |= range[0] <= furthest && range[1] > nearest;
			}
		}
		for (int s = 0; s <= groups.length; s++) {
			if (used[s]) {
				while (SLICES.size() <= s) {
					SLICES.add(new Slice(SLICES.size()));
				}
				collector.order(orderOfSlice.applyAsInt(s)).submitCustomGeometry(poseStack, RenderTypes.translucentMovingBlock(), SLICES.get(s));
			}
		}
	}

	/** The squared distances from the camera of the nearest and furthest points a section draws at. */
	private static double[] squaredDistances(Visible visible) {
		// A block or more of room: some outlines and markers reach a little past their block.
		double minX = visible.section.origin.getX() + visible.set.offset.getX() - 1 - camera.x;
		double minY = visible.section.origin.getY() + visible.set.offset.getY() - 1 - camera.y;
		double minZ = visible.section.origin.getZ() + visible.set.offset.getZ() - 1 - camera.z;
		double maxX = minX + 18;
		double maxY = minY + 18;
		double maxZ = minZ + 18;
		double nearX = Math.max(0, Math.max(minX, -maxX));
		double nearY = Math.max(0, Math.max(minY, -maxY));
		double nearZ = Math.max(0, Math.max(minZ, -maxZ));
		double farX = Math.max(Math.abs(minX), Math.abs(maxX));
		double farY = Math.max(Math.abs(minY), Math.abs(maxY));
		double farZ = Math.max(Math.abs(minZ), Math.abs(maxZ));
		return new double[] {nearX * nearX + nearY * nearY + nearZ * nearZ, farX * farX + farY * farY + farZ * farZ};
	}

	private static void addVisible(MeshSet set, List<Section> sections) {
		for (Section section : sections) {
			if (section.faces != null || section.lines != null) {
				VISIBLE.add(new Visible(set, section));
			}
		}
	}

	/** Everything a section's look depends on besides its blocks and their surroundings. */
	private static int settingsKey() {
		return Objects.hash(HologramSettings.opacityByte(), HologramSettings.hidePlacements(), HologramSettings.hideBreaks(),
			HologramSettings.sliceMinX(), HologramSettings.sliceMaxX(), HologramSettings.sliceMinY(),
			HologramSettings.sliceMaxY(), HologramSettings.sliceMinZ(), HologramSettings.sliceMaxZ(),
			Minecraft.getInstance().gameRenderer.useImprovedTransparency());
	}

	// —— Changes in the real world ——

	/** Blocks of the real world from {@code min} to {@code max} changed: what's shown there may too. */
	public static void worldChanged(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
		markDirty(current, minX, minY, minZ, maxX, maxY, maxZ);
	}

	private static void markDirty(@Nullable MeshSet set, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
		if (set == null || set.sections.isEmpty()) {
			return;
		}
		// One more each way: a block's faces and whether it's hidden depend on its neighbours.
		int fromX = SectionPos.blockToSectionCoord(minX - 1 - set.offset.getX());
		int fromY = SectionPos.blockToSectionCoord(minY - 1 - set.offset.getY());
		int fromZ = SectionPos.blockToSectionCoord(minZ - 1 - set.offset.getZ());
		int toX = SectionPos.blockToSectionCoord(maxX + 1 - set.offset.getX());
		int toY = SectionPos.blockToSectionCoord(maxY + 1 - set.offset.getY());
		int toZ = SectionPos.blockToSectionCoord(maxZ + 1 - set.offset.getZ());
		if ((long) (toX - fromX + 1) * (toY - fromY + 1) * (toZ - fromZ + 1) > set.sections.size()) {
			for (Section section : set.sections.values()) {
				int x = SectionPos.x(section.key);
				int y = SectionPos.y(section.key);
				int z = SectionPos.z(section.key);
				if (x >= fromX && x <= toX && y >= fromY && y <= toY && z >= fromZ && z <= toZ) {
					section.dirty = true;
				}
			}
			return;
		}
		for (int x = fromX; x <= toX; x++) {
			for (int y = fromY; y <= toY; y++) {
				for (int z = fromZ; z <= toZ; z++) {
					Section section = set.sections.get(SectionPos.asLong(x, y, z));
					if (section != null) {
						section.dirty = true;
					}
				}
			}
		}
	}

	/** Nothing is shown: the graphics card's memory is given back. */
	public static void clear() {
		if (current != null) {
			current.close();
			current = null;
		}
		if (leaving != null) {
			leaving.close();
			leaving = null;
		}
		VISIBLE.clear();
		PREPARED.clear();
		markerDrawn = true;
		undrawnFrames = 0;
	}

	private static void giveUp() {
		givenUp = true;
		clear();
	}

	// —— Building a section ——

	private static ByteBufferBuilder bytes(@Nullable ByteBufferBuilder existing, int size) {
		return existing != null ? existing : new ByteBufferBuilder(size);
	}

	private static void build(Minecraft client, ClientLevel level, HologramView view, MeshSet set, Section section,
		List<Map.Entry<BlockPos, BlockChange>> entries) {
		section.dirty = false;
		RenderType faceType = RenderTypes.translucentMovingBlock();
		RenderType lineType = HologramStyle.lines();
		faceBytes = bytes(faceBytes, 1 << 20);
		lineBytes = bytes(lineBytes, 1 << 20);
		BufferBuilder faces = new BufferBuilder(faceBytes, faceType.primitiveTopology(), faceType.format());
		BufferBuilder lines = new BufferBuilder(lineBytes, lineType.primitiveTopology(), lineType.format());
		HologramSectionBuilder.Output out = HologramSectionBuilder.Output.kept(faces, lines);
		var models = new HologramSectionBuilder(client, level, view, view.inWorld(section.origin), out).addAll(entries);

		section.close();
		section.models = models.isEmpty() ? List.of() : models;
		MeshData faceMesh = faces.build();
		if (faceMesh != null) {
			try (faceMesh) {
				section.faces = RenderSystem.getDevice().createBuffer(() -> "Hologram section faces", GpuBuffer.USAGE_VERTEX, faceMesh.vertexBuffer());
				section.faceIndexCount = faceMesh.drawState().indexCount();
				section.faceOrder.centroids = out.centroids();
				section.faceOrder.indexType = faceMesh.drawState().indexType();
			}
		}
		MeshData lineMesh = lines.build();
		if (lineMesh != null) {
			try (lineMesh) {
				section.lines = RenderSystem.getDevice().createBuffer(() -> "Hologram section outlines", GpuBuffer.USAGE_VERTEX, lineMesh.vertexBuffer());
				section.lineIndexCount = lineMesh.drawState().indexCount();
			}
		}
	}

	// —— While the game draws the frame ——

	/**
	 * Before any drawing: puts the faces of sections near the camera in order from it, and readies
	 * each section's place relative to the camera. Called by {@code RenderTypeFeatureRendererMixin}.
	 */
	public static void prepare() {
		if (preparedThisFrame) {
			// Once for all the slices.
			return;
		}
		preparedThisFrame = true;
		preparedSlices = thresholds.length + 1;
		markerDrawn = true;
		undrawnFrames = 0;
		PREPARED.clear();
		if (VISIBLE.isEmpty()) {
			return;
		}
		try {
			RenderType faceType = RenderTypes.translucentMovingBlock();
			RenderType lineType = HologramStyle.lines();
			PreparedRenderType faceBase = faceType.prepare();
			PreparedRenderType lineBase = lineType.prepare();
			Matrix4f faceView = transformBase(faceType);
			Matrix4f lineView = transformBase(lineType);
			Matrix4f faceTexture = ((RenderSetupAccessor) (Object) ((RenderTypeAccessor) faceType).survivalcreativity$getSetup())
				.survivalcreativity$getTextureTransform().createMatrix();
			Matrix4f lineTexture = ((RenderSetupAccessor) (Object) ((RenderTypeAccessor) lineType).survivalcreativity$getSetup())
				.survivalcreativity$getTextureTransform().createMatrix();
			boolean sort = !Minecraft.getInstance().gameRenderer.useImprovedTransparency();
			long deadline = System.nanoTime() + SORT_NANOS_PER_FRAME;
			int faceIndices = 0;
			int lineIndices = 0;
			// Nearest first for ordering faces, so those get it when time runs short.
			for (int i = VISIBLE.size() - 1; i >= 0; i--) {
				Visible visible = VISIBLE.get(i);
				Section section = visible.section;
				if (section.faces != null && section.faceOrder.centroids != null
					&& (!section.faceOrder.isSorted() || (sort && System.nanoTime() < deadline))) {
					sort(visible, section.faceOrder);
				}
			}
			for (Visible visible : VISIBLE) {
				Section section = visible.section;
				double x = section.origin.getX() + visible.set.offset.getX() - camera.x;
				double y = section.origin.getY() + visible.set.offset.getY() - camera.y;
				double z = section.origin.getZ() + visible.set.offset.getZ() - camera.z;
				PreparedRenderType faces = null;
				PreparedRenderType lines = null;
				if (section.faces != null) {
					Matrix4f view = new Matrix4f(faceView).translate((float) x, (float) y, (float) z);
					faces = new PreparedRenderType(faceBase.name(), faceBase.pipelineProvider(),
						RenderSystem.getDynamicUniforms().writeTransform(view, faceTexture), faceBase.textures());
					if (!section.faceOrder.isSorted()) {
						faceIndices = Math.max(faceIndices, section.faceIndexCount);
					}
				}
				if (section.lines != null) {
					Matrix4f view = new Matrix4f(lineView).translate((float) x, (float) y, (float) z);
					lines = new PreparedRenderType(lineBase.name(), lineBase.pipelineProvider(),
						RenderSystem.getDynamicUniforms().writeTransform(view, lineTexture), lineBase.textures());
					lineIndices = Math.max(lineIndices, section.lineIndexCount);
				}
				PREPARED.add(new Prepared(section, faces, lines, cuts(section.faceOrder, -x, -y, -z)));
			}
			if (faceIndices > 0) {
				RenderSystem.getSequentialBuffer(faceType.primitiveTopology()).requestIndexCount(faceIndices);
			}
			if (lineIndices > 0) {
				RenderSystem.getSequentialBuffer(lineType.primitiveTopology()).requestIndexCount(lineIndices);
			}
		} catch (RuntimeException | LinkageError e) {
			LOGGER.error("Couldn't prepare the hologram for drawing; drawing holograms block by block from now on.", e);
			PREPARED.clear();
			giveUp();
		}
	}

	/** The camera's turn, and what the render type itself adds (outlines are nudged towards the eye). */
	private static Matrix4f transformBase(RenderType type) {
		Matrix4f view = RenderSystem.getModelViewMatrixCopy();
		var layering = ((RenderSetupAccessor) (Object) ((RenderTypeAccessor) type).survivalcreativity$getSetup())
			.survivalcreativity$getLayeringTransform().getModifier();
		if (layering != null) {
			layering.accept(view);
		}
		return view;
	}

	/**
	 * Where in its order each slice starts: slice {@code s} draws quads {@code cuts[s]} up to
	 * {@code cuts[s + 1]}. Null if they aren't in order, when they're all drawn with the last slice.
	 */
	private static int @Nullable [] cuts(Order order, double cameraX, double cameraY, double cameraZ) {
		int[] quads = order.quads;
		CompactVectorArray centroids = order.centroids;
		if (!order.isSorted() || quads == null || centroids == null) {
			return null;
		}
		int[] cuts = new int[thresholds.length + 2];
		cuts[thresholds.length + 1] = quads.length;
		Vector3f centroid = new Vector3f();
		for (int s = 1; s <= thresholds.length; s++) {
			// The first quad no further than the group's furthest model.
			int low = cuts[s - 1];
			int high = quads.length;
			while (low < high) {
				int middle = (low + high) >>> 1;
				centroids.get(quads[middle], centroid);
				double dx = centroid.x - cameraX;
				double dy = centroid.y - cameraY;
				double dz = centroid.z - cameraZ;
				if (dx * dx + dy * dy + dz * dz > thresholds[s - 1]) {
					low = middle + 1;
				} else {
					high = middle;
				}
			}
			cuts[s] = low;
		}
		return cuts;
	}

	private static void sort(Visible visible, Order order) {
		Section section = visible.section;
		double x = camera.x - section.origin.getX() - visible.set.offset.getX();
		double y = camera.y - section.origin.getY() - visible.set.offset.getY();
		double z = camera.z - section.origin.getZ() - visible.set.offset.getZ();
		long cell = BlockPos.asLong((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
		if (cell == order.sortedFor && order.isSorted()) {
			return;
		}
		int[] quads = VertexSorting.byDistance((float) x, (float) y, (float) z).sort(order.centroids);
		int size = order.indexType.bytes;
		indexBytes = bytes(indexBytes, 1 << 18);
		long pointer = indexBytes.reserve(quads.length * 6 * size);
		for (int quad : quads) {
			int first = quad * 4;
			// The same corners, in the same turn, as the game's own sorted quads.
			pointer = putIndex(pointer, size, first);
			pointer = putIndex(pointer, size, first + 1);
			pointer = putIndex(pointer, size, first + 2);
			pointer = putIndex(pointer, size, first + 2);
			pointer = putIndex(pointer, size, first + 3);
			pointer = putIndex(pointer, size, first);
		}
		ByteBufferBuilder.Result sorted = indexBytes.build();
		if (sorted == null) {
			return;
		}
		try (sorted) {
			GpuBuffer indices = RenderSystem.getDevice().createBuffer(() -> "Hologram section order", GpuBuffer.USAGE_INDEX, sorted.byteBuffer());
			if (order.indices != null) {
				order.indices.close();
			}
			order.indices = indices;
			order.quads = quads;
			order.sortedFor = cell;
		}
	}

	private static long putIndex(long pointer, int size, int index) {
		if (size == 2) {
			MemoryUtil.memPutShort(pointer, (short) index);
		} else {
			MemoryUtil.memPutInt(pointer, index);
		}
		return pointer + size;
	}

	/**
	 * Draws one slice of the sections' faces, far to near, and with the last slice all their
	 * outlines, as the game would have drawn the same geometry handed to it block by block.
	 * Called by {@code RenderTypeFeatureRendererMixin}.
	 */
	public static void draw(RenderPass pass, @Nullable OitStage stage, int slice) {
		if (PREPARED.isEmpty()) {
			return;
		}
		try {
			PrimitiveTopology faceTopology = RenderTypes.translucentMovingBlock().primitiveTopology();
			for (Prepared prepared : PREPARED) {
				Section section = prepared.section;
				if (prepared.faces != null && section.faces != null && !section.faces.isClosed()) {
					drawPart(prepared.faces, section.faces, section.faceIndexCount, section.faceOrder, prepared.faceCuts,
						faceTopology, slice, pass, stage);
				}
			}
			if (slice != preparedSlices - 1) {
				return;
			}
			PrimitiveTopology lineTopology = HologramStyle.lines().primitiveTopology();
			for (Prepared prepared : PREPARED) {
				Section section = prepared.section;
				if (prepared.lines != null && section.lines != null && !section.lines.isClosed()) {
					drawOne(prepared.lines, new StagedVertexBuffer.ExecuteInfo(section.lines, null,
						RenderSystem.getSequentialBuffer(lineTopology).type(), 0, 0, section.lineIndexCount, lineTopology), pass, stage);
				}
			}
		} catch (RuntimeException | LinkageError e) {
			LOGGER.error("Couldn't draw the hologram from the graphics card; drawing holograms block by block from now on.", e);
			giveUp();
		}
	}

	/** Draws what of a section's faces falls in {@code slice}. */
	private static void drawPart(PreparedRenderType type, GpuBuffer vertices, int indexCount, Order order, int @Nullable [] cuts,
		PrimitiveTopology topology, int slice, RenderPass pass, @Nullable OitStage stage) {
		if (cuts == null || !order.isSorted()) {
			if (slice == preparedSlices - 1) {
				drawOne(type, new StagedVertexBuffer.ExecuteInfo(vertices, null, RenderSystem.getSequentialBuffer(topology).type(), 0, 0,
					indexCount, topology), pass, stage);
			}
			return;
		}
		if (slice + 1 >= cuts.length) {
			return;
		}
		int quads = cuts[slice + 1] - cuts[slice];
		if (quads > 0) {
			drawOne(type, new StagedVertexBuffer.ExecuteInfo(vertices, order.indices, order.indexType, 0, cuts[slice] * 6,
				quads * 6, topology), pass, stage);
		}
	}

	private static void drawOne(PreparedRenderType type, StagedVertexBuffer.ExecuteInfo info, RenderPass pass, @Nullable OitStage stage) {
		if (stage != null) {
			type.drawFromBufferOit(info, stage, pass);
		} else {
			type.drawFromBuffer(info, pass);
		}
	}

	/** Which slice of the hologram {@code renderer} marks, or -1 if it isn't one of its markers. */
	public static int sliceOf(Object renderer) {
		return renderer instanceof Slice slice ? slice.index : -1;
	}
}
