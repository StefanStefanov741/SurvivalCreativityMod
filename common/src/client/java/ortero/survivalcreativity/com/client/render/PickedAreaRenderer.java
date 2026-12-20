package ortero.survivalcreativity.com.client.render;

import com.mojang.blaze3d.vertex.PoseStack;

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
 * saving keeps. Drawn through blocks, so its far edges show behind the build.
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
		BlockPos first = BuildPickSession.INSTANCE.corner(0);
		BlockPos second = BuildPickSession.INSTANCE.corner(1);
		if (first == null || second == null) {
			return;
		}
		BlockPos min = BlockPos.min(first, second);
		BlockPos max = BlockPos.max(first, second);
		Vec3 camera = levelState.cameraRenderState.pos;
		float pulse = 0.5F + 0.5F * Mth.sin((Util.getMillis() % 3000L) / 3000.0F * Mth.TWO_PI);
		int color = ARGB.color(170 + (int) (85 * pulse), RGB);

		poseStack.pushPose();
		poseStack.translate(min.getX() - MARGIN - camera.x, min.getY() - MARGIN - camera.y, min.getZ() - MARGIN - camera.z);
		var box = Shapes.box(0, 0, 0,
			max.getX() - min.getX() + 1 + 2 * MARGIN,
			max.getY() - min.getY() + 1 + 2 * MARGIN,
			max.getZ() - min.getZ() + 1 + 2 * MARGIN);
		collector.submitShapeOutline(poseStack, box, GhostBlockRenderer.lines(), color, 2.5F, false);
		poseStack.popPose();
	}
}
