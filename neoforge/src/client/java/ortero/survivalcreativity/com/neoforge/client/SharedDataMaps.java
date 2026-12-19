package ortero.survivalcreativity.com.neoforge.client;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.DefaultDataComponentsBoundEvent;
import net.neoforged.neoforge.registries.BaseMappedRegistry;
import net.neoforged.neoforge.registries.datamaps.DataMapsUpdatedEvent;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.PlatformHelper;

/**
 * NeoForge's data maps (furnace fuels, compostables, oxidizing blocks, …) of the registries
 * shared by the whole game. Loading datapacks for a private world replaces them like tags.
 */
public final class SharedDataMaps implements PlatformHelper.SharedRegistryData {
	private final RegistryAccess access;
	private final boolean privateWorld;
	private final Map<Registry<?>, Map<Object, Object>> dataMaps = new HashMap<>();

	public SharedDataMaps(RegistryAccess access, boolean privateWorld) {
		this.access = access;
		this.privateWorld = privateWorld;
		BuiltInRegistries.REGISTRY.forEach(this::refresh);
	}

	@Override
	public void refresh(Registry<?> registry) {
		// Registries only one world knows aren't shared, and don't need to be put back.
		if (BuiltInRegistries.REGISTRY.getValue(registry.key().identifier()) == registry) {
			dataMaps.put(registry, new HashMap<>(dataMapsOf(registry)));
		}
	}

	@Override
	public void restore() {
		dataMaps.forEach((registry, saved) -> {
			Map<Object, Object> current = dataMapsOf(registry);
			if (current.equals(saved)) {
				return;
			}
			current.clear();
			current.putAll(saved);
			// NeoForge and mods derive lookups from these, such as which block an axe scrapes to.
			post(new DataMapsUpdatedEvent(access, registry, privateWorld
				? DataMapsUpdatedEvent.UpdateCause.SERVER_RELOAD
				: DataMapsUpdatedEvent.UpdateCause.CLIENT_SYNC));
		});
		post(new DefaultDataComponentsBoundEvent(!privateWorld, false));
	}

	/** Another mod's problem with this must not keep the player from getting in or out. */
	private static void post(Event event) {
		try {
			NeoForge.EVENT_BUS.post(event);
		} catch (RuntimeException e) {
			SurvivalCreativityMod.LOGGER.error("Error while switching the shared registry data", e);
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Map<Object, Object> dataMapsOf(Registry<?> registry) {
		return registry instanceof BaseMappedRegistry mapped ? (Map) mapped.getDataMaps() : new HashMap<>();
	}
}
