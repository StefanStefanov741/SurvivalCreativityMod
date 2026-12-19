package ortero.survivalcreativity.com.client.sandbox;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.ReloadableServerResources;

/** Mixed into {@code RecipeManager}: leads back to the loaded datapack contents it belongs to. */
public interface ServerResourcesHolder {
	@Nullable ReloadableServerResources survivalcreativity$getServerResources();

	void survivalcreativity$setServerResources(ReloadableServerResources resources);
}
