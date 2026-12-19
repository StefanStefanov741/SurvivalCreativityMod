package ortero.survivalcreativity.com.client;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.jetbrains.annotations.Nullable;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MeshView;
import net.fabricmc.fabric.api.client.renderer.v1.render.submit.ExtendedBlockModelSubmit;
import net.fabricmc.fabric.api.client.renderer.v1.render.submit.ExtendedItemSubmit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.feature.BlockModelFeatureRenderer;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.AtlasManager;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public class FabricPlatformHelper implements PlatformHelper {
	@Override
	public boolean canSendC2S(CustomPacketPayload.Type<?> type) {
		return ClientPlayNetworking.canSend(type);
	}

	@Override
	public void sendC2S(CustomPacketPayload payload) {
		ClientPlayNetworking.send(payload);
	}

	/** Fabric API has its own kinds, which can also carry meshes. */
	@Override
	public SubmitNode unwrapSubmit(SubmitNode node) {
		return switch (node) {
			case ExtendedBlockModelSubmit block -> new BlockModelFeatureRenderer.Submit(
				block.pose(),
				block.renderTypeFunction().apply(ChunkSectionLayer.CUTOUT),
				withMesh(block.modelParts(), block.mesh()),
				block.tintLayers(),
				block.lightCoords(),
				block.overlayCoords(),
				block.tintColor(),
				block.sheetedDecalPose());
			case ExtendedItemSubmit item -> new ItemFeatureRenderer.Submit(
				item.pose(),
				item.displayContext(),
				item.lightCoords(),
				item.overlayCoords(),
				item.outlineColor(),
				item.tintLayers(),
				Stream.concat(item.quads().stream(), quads(item.mesh()).stream()).toList(),
				item.foilType());
			default -> node;
		};
	}

	private static List<BlockStateModelPart> withMesh(List<BlockStateModelPart> parts, @Nullable MeshView mesh) {
		List<BakedQuad> quads = quads(mesh);
		if (quads.isEmpty()) {
			return parts;
		}
		List<BlockStateModelPart> all = new ArrayList<>(parts);
		all.add(new MeshPart(quads));
		return all;
	}

	private static List<BakedQuad> quads(@Nullable MeshView mesh) {
		if (mesh == null || mesh.size() == 0) {
			return List.of();
		}
		List<BakedQuad> quads = new ArrayList<>(mesh.size());
		AtlasManager atlases = Minecraft.getInstance().getAtlasManager();
		mesh.forEach(quad -> quads.add(
			quad.toBakedQuad(atlases.getAtlasOrThrow(quad.atlas().getId()).spriteFinder().find(quad))));
		return quads;
	}

	/** Only ever asked for its quads. */
	private record MeshPart(List<BakedQuad> quads) implements BlockStateModelPart {
		@Override
		public List<BakedQuad> getQuads(@Nullable Direction direction) {
			return direction == null ? quads : List.of();
		}

		@Override
		public boolean useAmbientOcclusion() {
			return false;
		}

		@Override
		public Material.Baked particleMaterial() {
			throw new UnsupportedOperationException();
		}

		@Override
		public int materialFlags() {
			return 0;
		}
	}
}
