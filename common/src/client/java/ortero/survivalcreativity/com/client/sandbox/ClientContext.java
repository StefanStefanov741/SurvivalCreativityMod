package ortero.survivalcreativity.com.client.sandbox;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.multiplayer.chat.report.ReportingContext;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.Connection;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;

import ortero.survivalcreativity.com.client.mixin.sandbox.MinecraftAccessor;

/**
 * Everything {@link Minecraft} keeps about the server it is connected to. The game has room
 * for one such set; with a private world open there are two, and {@link Sandbox} installs
 * whichever one the code about to run belongs to.
 */
final class ClientContext {
	private @Nullable ClientLevel level;
	private @Nullable LocalPlayer player;
	private @Nullable MultiPlayerGameMode gameMode;
	private @Nullable IntegratedServer server;
	private @Nullable Connection pendingConnection;
	private boolean localServer;
	private @Nullable ReportingContext reportingContext;
	private @Nullable HitResult hitResult;
	private @Nullable Entity crosshairPickEntity;
	private @Nullable Entity cameraEntity;

	private ClientContext() {
	}

	/** The state of a game that has just started connecting to {@code server}. */
	static ClientContext connecting(Minecraft client, IntegratedServer server, Connection connection) {
		ClientContext context = new ClientContext();
		context.server = server;
		context.localServer = true;
		context.pendingConnection = connection;
		context.reportingContext = ((MinecraftAccessor) client).survivalcreativity$getReportingContext();
		return context;
	}

	static ClientContext empty() {
		return new ClientContext();
	}

	@Nullable LocalPlayer player() {
		return player;
	}

	@Nullable MultiPlayerGameMode gameMode() {
		return gameMode;
	}

	void capture(Minecraft client) {
		MinecraftAccessor accessor = (MinecraftAccessor) client;
		level = client.level;
		player = client.player;
		gameMode = client.gameMode;
		server = accessor.survivalcreativity$getServer();
		pendingConnection = accessor.survivalcreativity$getPendingConnection();
		localServer = accessor.survivalcreativity$isLocalServer();
		reportingContext = accessor.survivalcreativity$getReportingContext();
		hitResult = client.hitResult;
		crosshairPickEntity = client.crosshairPickEntity;
		cameraEntity = client.getCameraEntity();
	}

	void install(Minecraft client) {
		MinecraftAccessor accessor = (MinecraftAccessor) client;
		client.level = level;
		client.player = player;
		client.gameMode = gameMode;
		accessor.survivalcreativity$setServer(server);
		accessor.survivalcreativity$setPendingConnection(pendingConnection);
		accessor.survivalcreativity$setLocalServer(localServer);
		accessor.survivalcreativity$setReportingContext(reportingContext);
		client.hitResult = hitResult;
		client.crosshairPickEntity = crosshairPickEntity;
		// Straight to the camera: Minecraft#setCameraEntity would also switch screen effects.
		client.gameRenderer.mainCamera().setEntity(cameraEntity);
	}
}
