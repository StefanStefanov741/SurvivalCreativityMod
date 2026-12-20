package ortero.survivalcreativity.com.client.imagination;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.saveddata.WeatherData;
import net.minecraft.world.phys.Vec3;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.sandbox.SandboxGenerator;
import ortero.survivalcreativity.com.client.sandbox.SandboxPlayerData;
import ortero.survivalcreativity.com.client.sandbox.SandboxRules;
import ortero.survivalcreativity.com.client.sandbox.SandboxServer;
import ortero.survivalcreativity.com.client.sandbox.SandboxWorld;

/**
 * A private copy of everything loaded around the player, for imagining on a server and for
 * picking a build to turn into a prefab.
 *
 * <p>The copy is taken in one go on the render thread ({@link #copy}) and turned into chunks
 * as the private server asks for them. Same coordinates, dimension settings, biomes, time and
 * weather as the real place, so what is built here lines up exactly.
 */
public final class SurroundingsWorld implements SandboxWorld {
	private static final int WEATHER_TICKS = 1_000_000;
	/** Chunks around the player kept loaded: the area {@link WorldSnapshot} compares. */
	private static final int KEPT_CHUNK_RADIUS = (WorldSnapshot.DEFAULT_RADIUS >> 4) + 1;

	private record SectionCopy(PalettedContainer<BlockState> states, PalettedContainerRO<Holder<Biome>> biomes) {
	}

	private record ChunkCopy(@Nullable SectionCopy[] sections, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
	}

	private record ClockCopy(ResourceKey<WorldClock> clock, long totalTicks, boolean stopped) {
	}

	/** Emptied as chunks are created; the private server keeps them from then on. */
	private final Map<ChunkPos, ChunkCopy> chunks = new ConcurrentHashMap<>();
	/** Every chunk there is a copy of; past them there is nothing. */
	private final Set<ChunkPos> copied = ConcurrentHashMap.newKeySet();
	private final List<ClockCopy> clocks = new ArrayList<>();
	private final @Nullable ResourceKey<DimensionType> dimensionKey;
	private final DimensionType dimension;
	private final int seaLevel;
	private final boolean flat;
	private final boolean raining;
	private final boolean thundering;
	private final double borderX;
	private final double borderZ;
	private final double borderSize;
	private final Vec3 position;
	private final float yRot;
	private final float xRot;
	private final CompoundTag player;

	private SurroundingsWorld(ClientLevel level, LocalPlayer player, boolean withItems) {
		this.dimensionKey = level.dimensionTypeRegistration().unwrapKey().orElse(null);
		this.dimension = level.dimensionType();
		this.seaLevel = level.getSeaLevel();
		this.flat = level.getLevelData().voidDarknessOnsetRange() < 2.0F;
		this.raining = level.isRaining();
		this.thundering = level.isThundering();
		this.borderX = level.getWorldBorder().getCenterX();
		this.borderZ = level.getWorldBorder().getCenterZ();
		this.borderSize = level.getWorldBorder().getSize();
		this.position = player.position();
		this.yRot = player.getYRot();
		this.xRot = player.getXRot();
		CompoundTag data = SandboxPlayerData.of(player, player.getAbilities().flying);
		if (!withItems) {
			data.remove("Inventory");
			data.remove("equipment");
		}
		this.player = data;
	}

	/** Render thread. */
	public static SurroundingsWorld copy(ClientLevel level, LocalPlayer player) {
		return copy(level, player, true);
	}

	/** @param withItems whether the player brings their items along */
	public static SurroundingsWorld copy(ClientLevel level, LocalPlayer player, boolean withItems) {
		SurroundingsWorld world = new SurroundingsWorld(level, player, withItems);
		long start = System.nanoTime();

		Map<ChunkPos, List<CompoundTag>> entities = new HashMap<>();
		for (Entity entity : level.entitiesForRendering()) {
			if (!isCopied(entity)) {
				continue;
			}
			CompoundTag tag = EntityNbt.save(entity);
			if (tag == null) {
				continue;
			}
			if (entity instanceof Mob) {
				tag.putBoolean("PersistenceRequired", true);
			}
			entities.computeIfAbsent(entity.chunkPosition(), pos -> new ArrayList<>()).add(tag);
		}

		ClientChunkCache cache = level.getChunkSource();
		ChunkPos center = player.chunkPosition();
		int radius = Math.max((int) Math.round(Math.sqrt(cache.getMaxChunksCount())), 8);
		Map<BlockPos, CompoundTag> complete = blockEntitiesOfOwnWorld(level, center, radius);
		for (int x = center.x() - radius; x <= center.x() + radius; x++) {
			for (int z = center.z() - radius; z <= center.z() + radius; z++) {
				LevelChunk chunk = cache.getChunk(x, z, false);
				if (chunk != null) {
					ChunkPos pos = new ChunkPos(x, z);
					world.chunks.put(pos, copyChunk(chunk, entities.getOrDefault(pos, List.of()), complete));
					world.copied.add(pos);
				}
			}
		}

		level.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK).listElements().forEach(clock -> {
			var instance = level.clockManager().getInstance(clock);
			world.clocks.add(new ClockCopy(clock.key(), instance.totalTicks(), instance.isPaused()));
		});
		SurvivalCreativityMod.LOGGER.info("Copied {} chunks around the player in {} ms",
			world.chunks.size(), (System.nanoTime() - start) / 1_000_000L);
		return world;
	}

	/** Leaves out other players and things in mid-air that would land or go off a second time. */
	private static boolean isCopied(Entity entity) {
		return !(entity instanceof Player
			|| entity instanceof Projectile
			|| entity instanceof PrimedTnt
			|| entity instanceof FallingBlockEntity
			|| entity instanceof ExperienceOrb)
			&& !entity.isPassenger()
			&& !entity.isRemoved();
	}

	/**
	 * In singleplayer, the block entities as the world itself has them. A server tells players
	 * only what they need to see, so chests would otherwise come along empty.
	 */
	private static Map<BlockPos, CompoundTag> blockEntitiesOfOwnWorld(ClientLevel level, ChunkPos center, int radius) {
		IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
		if (server == null) {
			return Map.of();
		}
		try {
			return server.submit(() -> {
				Map<BlockPos, CompoundTag> result = new HashMap<>();
				ServerLevel own = server.getLevel(level.dimension());
				if (own == null) {
					return result;
				}
				var registries = own.registryAccess();
				for (int x = center.x() - radius; x <= center.x() + radius; x++) {
					for (int z = center.z() - radius; z <= center.z() + radius; z++) {
						LevelChunk chunk = own.getChunkSource().getChunkNow(x, z);
						if (chunk == null) {
							continue;
						}
						for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
							try {
								result.put(blockEntity.getBlockPos(), blockEntity.saveWithFullMetadata(registries));
							} catch (RuntimeException e) {
								SurvivalCreativityMod.LOGGER.warn("Could not copy block entity at {}", blockEntity.getBlockPos(), e);
							}
						}
					}
				}
				return result;
			}).get(10, TimeUnit.SECONDS);
		} catch (Exception e) {
			SurvivalCreativityMod.LOGGER.warn("Could not read block entities of the world, copying what is shown instead", e);
			return Map.of();
		}
	}

	private static ChunkCopy copyChunk(LevelChunk chunk, List<CompoundTag> entities, Map<BlockPos, CompoundTag> complete) {
		LevelChunkSection[] sections = chunk.getSections();
		SectionCopy[] copies = new SectionCopy[sections.length];
		for (int i = 0; i < sections.length; i++) {
			// A section's biomes are only ever replaced as a whole, so they needn't be copied.
			copies[i] = new SectionCopy(
				sections[i].hasOnlyAir() ? null : sections[i].getStates().copy(), sections[i].getBiomes());
		}
		List<CompoundTag> blockEntities = new ArrayList<>();
		var registries = chunk.getLevel().registryAccess();
		for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
			CompoundTag own = complete.get(blockEntity.getBlockPos());
			if (own != null) {
				blockEntities.add(own);
				continue;
			}
			try {
				blockEntities.add(blockEntity.saveWithFullMetadata(registries));
			} catch (RuntimeException e) {
				SurvivalCreativityMod.LOGGER.warn("Could not copy block entity at {}", blockEntity.getBlockPos(), e);
			}
		}
		return new ChunkCopy(copies, blockEntities, entities);
	}

	// —— Private server side ——

	@Override
	public String name() {
		return "Imagination";
	}

	@Override
	public Holder<DimensionType> dimensionType(HolderLookup.Provider registries) {
		var types = registries.lookupOrThrow(Registries.DIMENSION_TYPE);
		Optional<Holder.Reference<DimensionType>> same = dimensionKey == null ? Optional.empty() : types.get(dimensionKey);
		return same.orElseGet(() -> types.getOrThrow(BuiltinDimensionTypes.OVERWORLD));
	}

	/**
	 * The private server only knows the game's own dimension types. If the real server changed
	 * this one (a taller world, say) or made up a new one, that has to be recreated. So does the
	 * End, which would otherwise start a new dragon fight.
	 */
	@Override
	public @Nullable DimensionType customDimensionType(HolderLookup.Provider registries) {
		DimensionType known = dimensionKey == null ? null
			: registries.lookupOrThrow(Registries.DIMENSION_TYPE).get(dimensionKey).map(Holder::value).orElse(null);
		if (known != null && !known.hasEnderDragonFight()
			&& known.minY() == dimension.minY() && known.height() == dimension.height()) {
			return null;
		}
		var clocks = registries.lookupOrThrow(Registries.WORLD_CLOCK);
		var timelines = registries.lookupOrThrow(Registries.TIMELINE);
		return new DimensionType(
			dimension.hasFixedTime(),
			dimension.hasSkyLight(),
			dimension.hasCeiling(),
			false,
			dimension.coordinateScale(),
			dimension.minY(),
			dimension.height(),
			dimension.logicalHeight(),
			(known != null ? known : dimension).infiniburn(),
			dimension.ambientLight(),
			dimension.monsterSettings(),
			dimension.skybox(),
			dimension.cardinalLightType(),
			// The client is only told about the visible attributes; the original has them all.
			(known != null ? known : dimension).attributes(),
			HolderSet.direct(dimension.timelines().stream()
				.flatMap(holder -> holder.unwrapKey().flatMap(timelines::get).stream())
				.toList()),
			dimension.defaultClock().flatMap(Holder::unwrapKey).flatMap(clocks::get));
	}

	@Override
	public SandboxGenerator generator(HolderLookup.Provider registries) {
		return new SandboxGenerator(
			SandboxGenerator.plains(registries), this::fill, dimension.minY(), dimension.height(), seaLevel);
	}

	/** Worker thread. Chunks that weren't loaded stay empty. */
	private void fill(ChunkAccess chunk, Registry<Biome> biomes) {
		ChunkCopy copy = chunks.remove(chunk.getPos());
		if (copy == null) {
			return;
		}
		LevelChunkSection[] sections = chunk.getSections();
		Map<Holder<Biome>, Holder<Biome>> known = new HashMap<>();
		for (int i = 0; i < Math.min(sections.length, copy.sections().length); i++) {
			SectionCopy section = copy.sections()[i];
			sections[i] = new LevelChunkSection(
				section.states() != null ? section.states() : sections[i].getStates(),
				translateBiomes(section.biomes(), sections[i].getBiomes(), biomes, known));
		}
		copy.blockEntities().forEach(chunk::setBlockEntityNbt);
		if (chunk instanceof ProtoChunk proto) {
			copy.entities().forEach(proto::addEntity);
		}
	}

	/** Same biomes, but the private server's own objects for them. */
	private static PalettedContainerRO<Holder<Biome>> translateBiomes(
		PalettedContainerRO<Holder<Biome>> source,
		PalettedContainerRO<Holder<Biome>> template,
		Registry<Biome> registry,
		Map<Holder<Biome>, Holder<Biome>> known
	) {
		Set<Holder<Biome>> present = new HashSet<>();
		source.forEachInPalette(present::add);
		for (Holder<Biome> biome : present) {
			known.computeIfAbsent(biome, key -> key.unwrapKey()
				.flatMap(registry::get)
				.<Holder<Biome>>map(reference -> reference)
				.orElseGet(() -> template.get(0, 0, 0)));
		}
		if (present.size() == 1) {
			return template.recreate(known.get(present.iterator().next()), 0);
		}
		PalettedContainer<Holder<Biome>> result = template.recreate();
		for (int y = 0; y < 16; y++) {
			for (int z = 0; z < 16; z++) {
				for (int x = 0; x < 16; x++) {
					result.setUnchecked(x, y, z, known.get(source.get(x, y, z)));
				}
			}
		}
		return result;
	}

	public boolean isCopied(ChunkPos pos) {
		return copied.contains(pos);
	}

	@Override
	public boolean isFlat() {
		return flat;
	}

	@Override
	public BlockPos spawnPos() {
		return BlockPos.containing(position);
	}

	@Override
	public float spawnYaw() {
		return yRot;
	}

	@Override
	public CompoundTag playerData() {
		return SandboxPlayerData.at(player, position, yRot, xRot);
	}

	@Override
	public void prepare(SandboxServer server, ServerLevel level) {
		SandboxRules.applyQuietWorld(server);
		GameRules rules = server.getGameRules();
		// The copy should only differ from the real place by what the player does.
		rules.set(GameRules.MOB_GRIEFING, false, server);
		rules.set(GameRules.ADVANCE_WEATHER, false, server);

		var border = level.getWorldBorder();
		border.setCenter(borderX, borderZ);
		border.setSize(borderSize);

		for (ClockCopy copy : clocks) {
			server.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK).get(copy.clock()).ifPresent(clock -> {
				server.clockManager().setTotalTicks(clock, copy.totalTicks());
				server.clockManager().setPaused(clock, copy.stopped());
			});
		}
		WeatherData weather = server.getWeatherData();
		weather.setRaining(raining);
		weather.setThundering(thundering);
		weather.setClearWeatherTime(raining ? 0 : WEATHER_TICKS);
		weather.setRainTime(WEATHER_TICKS);
		weather.setThunderTime(WEATHER_TICKS);
		level.setRainLevel(raining ? 1.0F : 0.0F);
		level.setThunderLevel(thundering ? 1.0F : 0.0F);

		ChunkPos center = ChunkPos.containing(spawnPos());
		for (int pass = 0; pass < 2; pass++) {
			for (int x = center.x() - KEPT_CHUNK_RADIUS; x <= center.x() + KEPT_CHUNK_RADIUS; x++) {
				for (int z = center.z() - KEPT_CHUNK_RADIUS; z <= center.z() + KEPT_CHUNK_RADIUS; z++) {
					// All tickets first, so the chunks load side by side.
					if (pass == 0) {
						level.getChunkSource().updateChunkForced(new ChunkPos(x, z), true);
					} else {
						level.getChunk(x, z);
					}
				}
			}
		}
	}
}
