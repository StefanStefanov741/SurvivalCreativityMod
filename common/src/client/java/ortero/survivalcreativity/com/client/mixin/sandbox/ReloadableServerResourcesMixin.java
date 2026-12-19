package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.ReloadableServerResources;
import net.minecraft.world.item.crafting.RecipeManager;

import ortero.survivalcreativity.com.client.sandbox.ServerResourcesHolder;

/** A private world in singleplayer reuses the real world's loaded datapacks; this is how it finds them. */
@Mixin(ReloadableServerResources.class)
public abstract class ReloadableServerResourcesMixin {
	@Shadow
	@Final
	private RecipeManager recipes;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void survivalcreativity$rememberOwner(CallbackInfo ci) {
		((ServerResourcesHolder) recipes).survivalcreativity$setServerResources((ReloadableServerResources) (Object) this);
	}
}
