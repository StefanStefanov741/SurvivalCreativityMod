package ortero.survivalcreativity.com.client.sandbox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;

import ortero.survivalcreativity.com.client.PlatformHelper;

/**
 * Block/item tags and default item components live in registries shared by the whole game.
 * Loading datapacks for a private world replaces them. This is a complete copy of either
 * world's version, so they can be swapped as the player goes back and forth.
 */
final class StaticRegistryState {
	private final List<RegistryState<?>> registries = new ArrayList<>();
	private final PlatformHelper.SharedRegistryData loaderData;

	private record RegistryState<T>(
		Registry<T> registry,
		Map<TagKey<T>, List<Holder<T>>> tags,
		Map<Holder.Reference<T>, DataComponentMap> components
	) {
		static <T> RegistryState<T> capture(Registry<T> registry) {
			Map<Holder.Reference<T>, DataComponentMap> components = new HashMap<>();
			registry.listElements().forEach(holder -> {
				if (holder.areComponentsBound()) {
					components.put(holder, holder.components());
				}
			});
			return new RegistryState<>(registry, captureTags(registry), components);
		}

		static <T> Map<TagKey<T>, List<Holder<T>>> captureTags(Registry<T> registry) {
			Map<TagKey<T>, List<Holder<T>>> tags = new HashMap<>();
			registry.getTags().forEach(tag -> tags.put(tag.key(), tag.stream().toList()));
			return tags;
		}

		RegistryState<T> withCurrentTags() {
			return new RegistryState<>(registry, captureTags(registry), components);
		}

		void restore() {
			registry.prepareTagReload(new TagLoader.LoadResult<>(registry.key(), tags)).apply();
			components.forEach(Holder.Reference::bindComponents);
		}
	}

	private StaticRegistryState(PlatformHelper.SharedRegistryData loaderData) {
		this.loaderData = loaderData;
	}

	/** Copies what is in effect right now, set up by the world {@code access} belongs to. */
	static StaticRegistryState capture(RegistryAccess access, boolean privateWorld) {
		StaticRegistryState state = new StaticRegistryState(
			PlatformHelper.INSTANCE.captureSharedRegistryData(access, privateWorld));
		for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
			state.registries.add(RegistryState.capture(registry));
		}
		return state;
	}

	/** The real server just sent new tags (its /reload): those are what has to come back. */
	void refreshTags() {
		registries.replaceAll(RegistryState::withCurrentTags);
	}

	/** The real server sent new loader data for one registry; like {@link #refreshTags()}. */
	void refreshLoaderData(Registry<?> registry) {
		loaderData.refresh(registry);
	}

	void restore() {
		registries.forEach(RegistryState::restore);
		loaderData.restore();
	}
}
