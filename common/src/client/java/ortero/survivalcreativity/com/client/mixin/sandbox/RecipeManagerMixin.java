package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import net.minecraft.server.ReloadableServerResources;
import net.minecraft.world.item.crafting.RecipeManager;

import ortero.survivalcreativity.com.client.sandbox.ServerResourcesHolder;

@Mixin(RecipeManager.class)
public abstract class RecipeManagerMixin implements ServerResourcesHolder {
	@Unique
	private @Nullable ReloadableServerResources survivalcreativity$serverResources;

	@Override
	public @Nullable ReloadableServerResources survivalcreativity$getServerResources() {
		return survivalcreativity$serverResources;
	}

	@Override
	public void survivalcreativity$setServerResources(ReloadableServerResources resources) {
		survivalcreativity$serverResources = resources;
	}
}
