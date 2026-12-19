package ortero.survivalcreativity.com.fabric.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import ortero.survivalcreativity.com.client.KeyActions;
import ortero.survivalcreativity.com.client.gui.ImaginationControlsScreen;
import ortero.survivalcreativity.com.client.imagination.ImaginationInteractions;
import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.imagination.ImaginationShare;
import ortero.survivalcreativity.com.client.sandbox.Sandbox;
import ortero.survivalcreativity.com.network.ShareImaginationS2CPayload;

public class SurvivalCreativityModFabricClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ModKeybindsFabric.register();

		UseBlockCallback.EVENT.register((player, level, hand, hitResult) -> {
			return ImaginationInteractions.onUseBlock(player, level, hand, hitResult);
		});
		ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> {
			ImaginationInteractions.onBlockBroken(level, player, pos, state);
		});

		ClientPlayNetworking.registerGlobalReceiver(ShareImaginationS2CPayload.TYPE, (payload, context) -> {
			ImaginationShare.handleLargeShareReceived(
				payload.shareId(),
				payload.senderName(),
				payload.imaginationName(),
				payload.data()
			);
		});

		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			if (!(screen instanceof CreativeModeInventoryScreen) || !ImaginationManager.INSTANCE.isEditing()) {
				return;
			}
			int buttonWidth = 110;
			int x = (scaledWidth - buttonWidth) / 2;
			int y = 6;
			Screens.getWidgets(screen).add(Button.builder(
				Component.translatable("screen.survivalcreativitymod.open_controls"),
				b -> client.gui.setScreen(new ImaginationControlsScreen(screen))
			).bounds(x, y, buttonWidth, 20).build());
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			if (Sandbox.INSTANCE.owns(handler)) {
				// Only a private world closing; the real connection is still there.
				return;
			}
			ImaginationManager.INSTANCE.abortSessionForDisconnect(client);
			ImaginationShare.clearPending();
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			if (Sandbox.INSTANCE.owns(handler)) {
				return;
			}
			client.execute(() -> ImaginationManager.INSTANCE.applyPendingRecovery(client));
		});

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.player == null || client.level == null) {
				return;
			}

			while (ModKeybindsFabric.TOGGLE_EDIT.consumeClick()) {
				KeyActions.toggleEdit(client);
			}
			while (ModKeybindsFabric.SAVE.consumeClick()) {
				KeyActions.save(client);
			}
			while (ModKeybindsFabric.OPEN_MENU.consumeClick()) {
				KeyActions.openMenu(client);
			}
			while (ModKeybindsFabric.HIDE_PREVIEW.consumeClick()) {
				KeyActions.hidePreview(client);
			}
			while (ModKeybindsFabric.SUMMON_BEDROCK.consumeClick()) {
				KeyActions.summonBedrock(client);
			}

			KeyActions.tick(client);
			ImaginationManager.INSTANCE.tick(client);
			ImaginationShare.tick(client);
			ImaginationInteractions.PendingPreviewPlace.tick(client);
		});
	}
}
