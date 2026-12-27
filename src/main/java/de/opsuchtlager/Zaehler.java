package de.opsuchtlager;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

/** Zählt, was in einer geöffneten Kiste liegt, auch in Shulker-Kisten und Bündeln darin. */
public final class Zaehler {
	/** Name wie am Markt (OAK_LOG) und Anzahl. */
	public final Map<String, Long> waren = new TreeMap<>();
	/** Umbenanntes, Verzaubertes, Benutztes: hat keinen Marktpreis, wird nur mit Namen aufgeführt. */
	public final Map<String, Long> besonderes = new TreeMap<>();
	private boolean etwas;

	static boolean passt(AbstractContainerMenu menu) {
		return menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu || menu instanceof DispenserMenu || menu instanceof HopperMenu;
	}

	/** Null, solange der Server den Inhalt noch nicht geschickt hat. */
	static Zaehler lies(AbstractContainerMenu menu) {
		Zaehler z = new Zaehler();
		for (Slot slot : menu.slots) if (!(slot.container instanceof Inventory)) z.dazu(slot.getItem(), 1, 0);
		return !z.etwas && menu.getStateId() == 0 ? null : z;
	}

	private void dazu(ItemStack stapel, long mal, int tiefe) {
		if (stapel.isEmpty() || tiefe > 4) return;
		etwas = true;
		long n = mal * stapel.getCount();
		if (normal(stapel)) waren.merge(BuiltInRegistries.ITEM.getKey(stapel.getItem()).getPath().toUpperCase(Locale.ROOT), n, Long::sum);
		else besonderes.merge(name(stapel), n, Long::sum);

		ItemContainerContents inhalt = stapel.get(DataComponents.CONTAINER);
		if (inhalt != null) for (ItemStack innen : inhalt.nonEmptyItems()) dazu(innen, n, tiefe + 1);
		BundleContents buendel = stapel.get(DataComponents.BUNDLE_CONTENTS);
		if (buendel != null) for (ItemStack innen : buendel.items()) dazu(innen, n, tiefe + 1);
	}

	private static boolean normal(ItemStack s) {
		if (s.isEnchanted() || s.isDamaged()) return false;
		PotionContents trank = s.get(DataComponents.POTION_CONTENTS);
		if (trank != null && !trank.equals(PotionContents.EMPTY)) return false;
		if (!s.getOrDefault(DataComponents.STORED_ENCHANTMENTS, net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY).isEmpty()) return false;
		return s.getHoverName().getString().equals(new ItemStack(s.getItem()).getHoverName().getString());
	}

	private static String name(ItemStack s) {
		String n = ChatFormatting.stripFormatting(s.getHoverName().getString());
		n = n == null ? "" : n.strip();
		if (n.isEmpty()) n = s.getItem().toString();
		return n.length() > 60 ? n.substring(0, 60) : n;
	}
}
