package ortero.survivalcreativity.com.neoforge.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

@Mixin(ServerLifecycleHooks.class)
public interface ServerLifecycleHooksAccessor {
	@Accessor("currentServer")
	static MinecraftServer survivalcreativity$getCurrentServer() {
		throw new AssertionError();
	}

	@Accessor("currentServer")
	static void survivalcreativity$setCurrentServer(MinecraftServer server) {
		throw new AssertionError();
	}
}
