package ortero.survivalcreativity.com.neoforge.client.mixin;

import java.util.function.Supplier;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.network.protocol.common.ClientCommonPacketListener;
import net.neoforged.neoforge.client.network.handling.ClientPayloadContext;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

/**
 * Mod messages don't go through the packet queue on NeoForge but queue plain tasks. Those have
 * to run in the world of the server that sent the message, like packets do.
 */
@Mixin(ClientPayloadContext.class)
public abstract class ClientPayloadContextMixin {
	@Shadow
	@Final
	private ClientCommonPacketListener listener;

	@ModifyVariable(
		method = "enqueueWork(Ljava/lang/Runnable;)Ljava/util/concurrent/CompletableFuture;",
		at = @At("HEAD"),
		argsOnly = true)
	private Runnable survivalcreativity$inOwnWorld(Runnable task) {
		return () -> Sandbox.INSTANCE.handleQueued(listener, () -> {
			task.run();
			return null;
		});
	}

	@ModifyVariable(
		method = "enqueueWork(Ljava/util/function/Supplier;)Ljava/util/concurrent/CompletableFuture;",
		at = @At("HEAD"),
		argsOnly = true)
	private <T> Supplier<T> survivalcreativity$inOwnWorld(Supplier<T> task) {
		return () -> Sandbox.INSTANCE.handleQueued(listener, task);
	}
}
