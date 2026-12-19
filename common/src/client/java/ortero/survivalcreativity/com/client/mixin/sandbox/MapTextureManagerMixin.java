package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.resources.MapTextureManager;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

/** Both worlds number their maps from zero; only the visible one may draw. */
@Mixin(MapTextureManager.class)
public abstract class MapTextureManagerMixin {
	@Inject(method = "update", at = @At("HEAD"), cancellable = true)
	private void survivalcreativity$ignoreHiddenWorld(MapId id, MapItemSavedData data, CallbackInfo ci) {
		if (Sandbox.INSTANCE.isBackground()) {
			ci.cancel();
		}
	}
}
