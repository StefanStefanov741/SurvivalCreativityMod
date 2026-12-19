package ortero.survivalcreativity.com.client.prefab;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;

import ortero.survivalcreativity.com.client.imagination.EntityNbt;

/**
 * What it takes to build a prefab, counted in items: a door is one, a double slab two, and
 * item frames, paintings and armor stands count along with what they hold.
 */
public final class PrefabMaterials {
	/** Blocks that hold several of the same item. */
	private static final List<IntegerProperty> AMOUNTS = List.of(
		BlockStateProperties.CANDLES,
		BlockStateProperties.PICKLES,
		BlockStateProperties.EGGS,
		BlockStateProperties.LAYERS,
		BlockStateProperties.FLOWER_AMOUNT,
		BlockStateProperties.SEGMENT_AMOUNT
	);
	private static final List<BooleanProperty> VINE_SIDES = List.of(
		BlockStateProperties.NORTH,
		BlockStateProperties.EAST,
		BlockStateProperties.SOUTH,
		BlockStateProperties.WEST,
		BlockStateProperties.UP
	);

	private final Map<String, Entry> entries = new LinkedHashMap<>();

	public record Entry(Component name, int count, ItemStack icon) {
		public String line() {
			return count + "× " + name.getString();
		}
	}

	private PrefabMaterials() {
	}

	/** Most needed first. */
	public static List<Entry> of(Prefab prefab, Level level) {
		PrefabMaterials materials = new PrefabMaterials();
		prefab.blocks().values().forEach(block -> materials.addBlock(block.state()));
		for (CompoundTag data : prefab.entities()) {
			Entity entity = EntityNbt.load(level, data);
			if (entity != null) {
				materials.addEntity(entity);
			}
		}
		List<Entry> result = new ArrayList<>(materials.entries.values());
		result.sort(Comparator.comparingInt(Entry::count).reversed()
			.thenComparing(entry -> entry.name().getString(), String.CASE_INSENSITIVE_ORDER));
		return result;
	}

	private void addBlock(BlockState state) {
		Block block = state.getBlock();
		if (state.getFluidState().isSource()) {
			Item bucket = BuiltInRegistries.ITEM.getValue(state.getFluidState().getType().getBucket());
			add(state.getFluidState().createLegacyBlock().getBlock().getName(), 1, new ItemStack(bucket));
		}
		if (block instanceof LiquidBlock || isOtherHalf(state)) {
			return;
		}
		if (block instanceof FlowerPotBlock pot && pot.getPotted() != Blocks.AIR) {
			addItem(Items.FLOWER_POT, 1);
			addItem(pot.getPotted().asItem(), 1);
			return;
		}
		Item item = block.asItem();
		if (item == Items.AIR) {
			add(block.getName(), 1, ItemStack.EMPTY);
		} else {
			addItem(item, itemsIn(state));
		}
	}

	/** Comes along when its other half is placed. */
	private static boolean isOtherHalf(BlockState state) {
		return state.getValueOrElse(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER) == DoubleBlockHalf.UPPER
			|| state.getValueOrElse(BlockStateProperties.BED_PART, BedPart.FOOT) == BedPart.HEAD
			|| state.getBlock() instanceof PistonHeadBlock
			|| state.getBlock() instanceof MovingPistonBlock;
	}

	private static int itemsIn(BlockState state) {
		if (state.getValueOrElse(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM) == SlabType.DOUBLE) {
			return 2;
		}
		if (state.getBlock() instanceof MultifaceBlock) {
			return Math.max(1, MultifaceBlock.availableFaces(state).size());
		}
		if (state.getBlock() instanceof VineBlock) {
			return Math.max(1, (int) VINE_SIDES.stream().filter(side -> state.getValueOrElse(side, false)).count());
		}
		for (IntegerProperty amount : AMOUNTS) {
			if (state.hasProperty(amount)) {
				return state.getValue(amount);
			}
		}
		return 1;
	}

	private void addEntity(Entity entity) {
		switch (entity) {
			case ItemFrame frame -> {
				addItem(frame instanceof GlowItemFrame ? Items.GLOW_ITEM_FRAME : Items.ITEM_FRAME, 1);
				addStack(frame.getItem());
			}
			case Painting ignored -> addItem(Items.PAINTING, 1);
			case LeashFenceKnotEntity ignored -> addItem(Items.LEAD, 1);
			case Cushion cushion -> addStack(cushion.getPickResult());
			case LivingEntity living -> {
				addStack(living.getPickResult());
				for (EquipmentSlot slot : EquipmentSlot.VALUES) {
					addStack(living.getItemBySlot(slot));
				}
			}
			// Displays can only be made with commands.
			default -> {
			}
		}
		entity.getPassengers().forEach(this::addEntity);
	}

	private void addStack(ItemStack stack) {
		if (stack != null && !stack.isEmpty()) {
			addItem(stack.getItem(), stack.getCount());
		}
	}

	private void addItem(Item item, int count) {
		ItemStack icon = new ItemStack(item);
		add(icon.getHoverName(), count, icon);
	}

	private void add(Component name, int count, ItemStack icon) {
		entries.merge(name.getString(), new Entry(name, count, icon),
			(a, b) -> new Entry(a.name(), a.count() + b.count(), a.icon()));
	}
}
