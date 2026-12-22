package ortero.survivalcreativity.com.client.render;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

import ortero.survivalcreativity.com.client.prefab.BuildPickSession;

/**
 * The box between the two corner blocks while picking a build: everything inside it is what
 * saving keeps. Drawn through blocks, so its far edges show behind the build. With a corner block
 * in hand, a faint cube also shows where a right click would put it.
 */
public final class PickedAreaRenderer {
	private static final int RGB = 0x7CFF9A;
	/** Just outside the blocks, so the lines don't sink into their faces. */
	private static final double MARGIN = 0.02;

	private PickedAreaRenderer() {
	}

	public static void render(SubmitNodeCollector collector, PoseStack poseStack, LevelRenderState levelState) {
		if (!BuildPickSession.INSTANCE.isInCopy()) {
			return;
		}
		Vec3 camera = levelState.cameraRenderState.pos;
		float pulse = 0.5F + 0.5F * Mth.sin((Util.getMillis() % 3000L) / 3000.0F * Mth.TWO_PI);
		Minecraft client = Minecraft.getInstance();
		BlockPos target = BuildPickSession.INSTANCE.cornerTarget(client);
		if (target != null && BuildPickSession.INSTANCE.hasRoomFor(client, target)) {
			outline(collector, poseStack, camera, target, target, ARGB.color(110 + (int) (60 * pulse), RGB), 1.5F);
		}
		BlockPos first = BuildPickSession.INSTANCE.corner(0);
		BlockPos second = BuildPickSession.INSTANCE.corner(1);
		if (first == null || second == null) {
			return;
		}
		outline(collector, poseStack, camera, first, second, ARGB.color(170 + (int) (85 * pulse), RGB), 2.5F);
	}

	private static void outline(SubmitNodeCollector collector, PoseStack poseStack, Vec3 camera, BlockPos first, BlockPos second, int color, float width) {
		BlockPos min = BlockPos.min(first, second);
		BlockPos max = BlockPos.max(first, second);
		poseStack.pushPose();
		poseStack.translate(min.getX() - MARGIN - camera.x, min.getY() - MARGIN - camera.y, min.getZ() - MARGIN - camera.z);
		var box = Shapes.box(0, 0, 0,
			max.getX() - min.getX() + 1 + 2 * MARGIN,
			max.getY() - min.getY() + 1 + 2 * MARGIN,
			max.getZ() - min.getZ() + 1 + 2 * MARGIN);
		collector.submitShapeOutline(poseStack, box, HologramStyle.lines(), color, width, false);
		poseStack.popPose();
	}
}
