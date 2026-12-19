package ortero.survivalcreativity.com.client.sandbox;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

import org.jetbrains.annotations.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.StructureSet;

/**
 * Generates empty chunks, optionally filled by a {@link ChunkFiller} (the copy of the
 * surroundings used by multiplayer imagination). No terrain, structures or mobs.
 */
public final class SandboxGenerator extends ChunkGenerator {
	/** Never registered: the private world's settings are never written to disk. */
	private final MapCodec<SandboxGenerator> codec = MapCodec.unit(this);
	private final @Nullable ChunkFiller filler;
	private final int minY;
	private final int height;
	private final int seaLevel;

	@FunctionalInterface
	public interface ChunkFiller {
		void fill(ChunkAccess chunk, Registry<Biome> biomes);
	}

	public SandboxGenerator(Holder<Biome> biome, @Nullable ChunkFiller filler, int minY, int height, int seaLevel) {
		super(new FixedBiomeSource(biome));
		this.filler = filler;
		this.minY = minY;
		this.height = height;
		this.seaLevel = seaLevel;
	}

	public static Holder<Biome> plains(HolderLookup.Provider registries) {
		return registries.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return codec;
	}

	@Override
	public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> structureSets, RandomState randomState, long seed) {
		return ChunkGeneratorStructureState.createForFlat(randomState, seed, getOrigin(randomState), biomeSource, Stream.empty());
	}

	@Override
	public CompletableFuture<ChunkAccess> buildTerrain(
		ChunkAccess chunk,
		Blender blender,
		RandomState randomState,
		StructureManager structureManager,
		@Nullable WorldGenRegion region,
		Set<Holder<Biome>> possibleBiomes
	) {
		if (filler != null) {
			filler.fill(chunk, structureManager.registryAccess().lookupOrThrow(Registries.BIOME));
		}
		return CompletableFuture.completedFuture(chunk);
	}

	@Override
	public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
	}

	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState randomState) {
		return new NoiseColumn(level.getMinY(), 0);
	}

	@Override
	public void addDebugScreenInfo(BiConsumer<String, String> addFact, RandomState randomState, BlockPos pos, SamplerContext context) {
	}

	@Override
	public int getMinY() {
		return minY;
	}

	@Override
	public int getGenDepth() {
		return height;
	}

	@Override
	public int getSeaLevel() {
		return seaLevel;
	}

	@Override
	public int getSpawnHeight(LevelHeightAccessor level) {
		return level.getMinY() + 64;
	}
}
