package ortero.survivalcreativity.com.client.sandbox;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistrationInfo;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.util.Util;
import net.minecraft.world.Difficulty;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.DataPackConfig;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.LevelDataAndDimensions;
import net.minecraft.world.level.storage.PrimaryLevelData;

import com.mojang.serialization.Lifecycle;

/**
 * Datapack contents (recipes, loot, commands, biomes, …) a private server runs on.
 *
 * <p>In singleplayer they are borrowed from the real world, so a private world opens at once
 * and behaves the same. On a server they aren't available — clients never receive them — so
 * the game's own (and installed mods') datapacks are loaded, once per connection.
 */
final class SandboxResources {
	private static final ResourceKey<DimensionType> CUSTOM_DIMENSION_TYPE =
		ResourceKey.create(Registries.DIMENSION_TYPE, SurvivalCreativityMod.id("copied"));

	private final CloseableResourceManager resourceManager;
	private final ReloadableServerResources contents;
	private final LayeredRegistryAccess<RegistryLayer> registries;
	private final WorldDataConfiguration configuration;
	/** Tags, item components, … to put in effect while in use. Null if the real world's are the same. */
	private final @Nullable StaticRegistryState staticState;

	private SandboxResources(
		CloseableResourceManager resourceManager,
		ReloadableServerResources contents,
		LayeredRegistryAccess<RegistryLayer> registries,
		WorldDataConfiguration configuration,
		@Nullable StaticRegistryState staticState
	) {
		this.resourceManager = resourceManager;
		this.contents = contents;
		this.registries = registries;
		this.configuration = configuration;
		this.staticState = staticState;
	}

	static @Nullable SandboxResources borrow(IntegratedServer real) {
		ReloadableServerResources contents =
			((ServerResourcesHolder) real.getRecipeManager()).survivalcreativity$getServerResources();
		if (contents == null) {
			return null;
		}
		return new SandboxResources(
			new Borrowed(real.getResourceManager()),
			contents,
			real.registries(),
			real.getWorldData().getDataConfiguration(),
			null);
	}

	/**
	 * Loads in the background. Vanilla finishes a load by replacing the shared tags and item
	 * components; the real world is still on screen at that point, so the result is copied and
	 * undone within the same step. {@link #applyStaticState} puts the copy in effect once a
	 * private world starts. (Finishing the load a second time instead isn't possible: loaders
	 * hand over some of their data only once.)
	 */
	static CompletableFuture<SandboxResources> load(Minecraft client, SandboxStorage.Folder folder, FeatureFlagSet features) {
		PackRepository packs = ServerPacksSource.createPackRepository(folder.access());
		WorldLoader.InitConfig config = new WorldLoader.InitConfig(
			new WorldLoader.PackConfig(packs, new WorldDataConfiguration(DataPackConfig.DEFAULT, features), false, false),
			Commands.CommandSelection.INTEGRATED,
			LevelBasedPermissionSet.GAMEMASTER);
		StaticRegistryState[] before = new StaticRegistryState[1];
		Executor main = task -> client.execute(() -> {
			before[0] = captureReal(client);
			task.run();
		});
		return WorldLoader.load(
			config,
			context -> new WorldLoader.DataLoadOutput<>(context.dataConfiguration(), context.datapackDimensions()),
			(resourceManager, contents, registries, configuration) -> {
				StaticRegistryState own = StaticRegistryState.capture(registries.compositeAccess(), true);
				before[0].restore();
				return new SandboxResources(resourceManager, contents, registries, configuration, own);
			},
			Util.backgroundExecutor(),
			main);
	}

	/** What the real world has set up, to be captured while nothing of a private world is in effect. */
	static StaticRegistryState captureReal(Minecraft client) {
		ClientPacketListener connection = client.getConnection();
		return StaticRegistryState.capture(
			connection != null ? connection.registryAccess() : RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY),
			false);
	}

	/** True if these were loaded for private worlds (and can be kept for the next one). */
	boolean replacesStaticState() {
		return staticState != null;
	}

	/** Puts this set's tags and item components in effect; see {@link StaticRegistryState}. */
	void applyStaticState() {
		if (staticState != null) {
			staticState.restore();
		}
	}

	void close() {
		if (staticState != null) {
			resourceManager.close();
		}
	}

	/** Wraps these contents and {@code world} into what a server needs to start. */
	WorldStem createStem(SandboxWorld world) {
		LayeredRegistryAccess<RegistryLayer> registries = this.registries;
		DimensionType customType = world.customDimensionType(registries.getAccessForLoading(RegistryLayer.DIMENSIONS));
		if (customType != null) {
			registries = withDimensionType(registries, customType);
		}
		HolderLookup.Provider lookup = registries.getAccessForLoading(RegistryLayer.DIMENSIONS);
		SandboxGenerator generator = world.generator(lookup);
		LevelStem stem = new LevelStem(
			customType != null
				? lookup.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(CUSTOM_DIMENSION_TYPE)
				: world.dimensionType(lookup),
			generator);
		WorldDimensions dimensions = new WorldDimensions(Map.of(LevelStem.OVERWORLD, stem));
		WorldDimensions.Complete complete =
			dimensions.bake(new MappedRegistry<>(Registries.LEVEL_STEM, Lifecycle.stable()).freeze());

		LevelSettings settings = new LevelSettings(
			world.name(),
			GameType.CREATIVE,
			new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false),
			true,
			configuration);
		PrimaryLevelData data = new PrimaryLevelData(
			settings,
			world.isFlat() ? PrimaryLevelData.SpecialWorldProperty.FLAT : PrimaryLevelData.SpecialWorldProperty.NONE,
			complete.lifecycle());
		data.setSpawn(LevelData.RespawnData.of(Level.OVERWORLD, world.spawnPos(), world.spawnYaw(), 0.0F));
		// Skips the vanilla search for a nice spawn point.
		data.setInitialized(true);

		return new WorldStem(
			resourceManager,
			contents,
			registries.replaceFrom(RegistryLayer.DIMENSIONS, complete.dimensionsRegistryAccess()),
			new LevelDataAndDimensions.WorldDataAndGenSettings(
				data, new WorldGenSettings(new WorldOptions(0L, false, false), dimensions)));
	}

	/** Registries with one more dimension type. The originals are left alone; they may be shared. */
	private static LayeredRegistryAccess<RegistryLayer> withDimensionType(
		LayeredRegistryAccess<RegistryLayer> registries,
		DimensionType type
	) {
		RegistryAccess.Frozen layer = registries.getLayer(RegistryLayer.WORLD);
		Registry<DimensionType> original = layer.lookupOrThrow(Registries.DIMENSION_TYPE);
		MappedRegistry<DimensionType> extended = new MappedRegistry<>(Registries.DIMENSION_TYPE, Lifecycle.stable());
		original.listElements().forEach(element -> extended.register(
			element.key(), element.value(), original.registrationInfo(element.key()).orElse(RegistrationInfo.BUILT_IN)));
		extended.register(CUSTOM_DIMENSION_TYPE, type, RegistrationInfo.BUILT_IN);
		extended.freeze();

		List<Registry<?>> replaced = new ArrayList<>();
		layer.registries().forEach(entry ->
			replaced.add(entry.key().equals(Registries.DIMENSION_TYPE) ? extended : entry.value()));
		return registries.replaceFrom(RegistryLayer.WORLD, new RegistryAccess.ImmutableRegistryAccess(replaced).freeze());
	}

	static PackRepository packRepository(SandboxStorage.Folder folder) {
		return ServerPacksSource.createPackRepository(folder.access());
	}

	/** The real world's resource manager; closing a private world must not close it. */
	private record Borrowed(ResourceManager parent) implements CloseableResourceManager {
		@Override
		public void close() {
		}

		@Override
		public java.util.Set<String> getNamespaces() {
			return parent.getNamespaces();
		}

		@Override
		public java.util.Optional<net.minecraft.server.packs.resources.Resource> getResource(net.minecraft.resources.Identifier location) {
			return parent.getResource(location);
		}

		@Override
		public java.util.List<net.minecraft.server.packs.resources.Resource> getResourceStack(net.minecraft.resources.Identifier location) {
			return parent.getResourceStack(location);
		}

		@Override
		public Map<net.minecraft.resources.Identifier, net.minecraft.server.packs.resources.Resource> listResources(
			String directory, ResourceManager.Selector selector) {
			return parent.listResources(directory, selector);
		}

		@Override
		public Map<net.minecraft.resources.Identifier, java.util.List<net.minecraft.server.packs.resources.Resource>> listResourceStacks(
			String directory, ResourceManager.Selector selector) {
			return parent.listResourceStacks(directory, selector);
		}

		@Override
		public java.util.stream.Stream<net.minecraft.server.packs.PackResources> listPacks() {
			return parent.listPacks();
		}
	}
}
