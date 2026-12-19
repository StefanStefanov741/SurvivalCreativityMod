package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.Options;

@Mixin(Options.class)
public interface OptionsAccessor {
	@Accessor("serverRenderDistance")
	int survivalcreativity$getServerRenderDistance();
}
