package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.chat.report.ReportingContext;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.Connection;

/** The connection-related state that has to be swapped between the real and the private server. */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {
	@Accessor("singleplayerServer")
	@Nullable IntegratedServer survivalcreativity$getServer();

	@Accessor("singleplayerServer")
	void survivalcreativity$setServer(@Nullable IntegratedServer server);

	@Accessor("pendingConnection")
	@Nullable Connection survivalcreativity$getPendingConnection();

	@Accessor("pendingConnection")
	void survivalcreativity$setPendingConnection(@Nullable Connection connection);

	@Accessor("isLocalServer")
	boolean survivalcreativity$isLocalServer();

	@Accessor("isLocalServer")
	void survivalcreativity$setLocalServer(boolean local);

	@Accessor("reportingContext")
	ReportingContext survivalcreativity$getReportingContext();

	@Accessor("reportingContext")
	void survivalcreativity$setReportingContext(ReportingContext context);
}
