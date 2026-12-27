package de.opsuchtlager;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/** Wo eine Kiste steht. Doppelkisten haben zwei Blöcke, die Endertruhe hat überall denselben Inhalt. */
public record Ort(String welt, List<BlockPos> bloecke, boolean ender) {
	/** Kiste, Fass, Shulker-Kiste und Ähnliches an dieser Stelle, sonst null. */
	public static Ort an(Level level, BlockPos pos) {
		String welt = level.dimension().identifier().toString();
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof EnderChestBlock) return new Ort(welt, List.of(pos.immutable()), true);
		if (!(level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity)) return null;
		if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			BlockPos zweite = pos.relative(ChestBlock.getConnectedDirection(state));
			return new Ort(welt, List.of(pos.immutable(), zweite.immutable()), false);
		}
		return new Ort(welt, List.of(pos.immutable()), false);
	}
}
