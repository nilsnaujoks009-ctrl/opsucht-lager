package de.opsuchtlager;

import java.io.Reader;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Deutsche Warennamen, egal in welcher Sprache das Spiel läuft. OPSUCHT schreibt sie im Markt immer deutsch. */
final class Namen {
	private static Map<String, String> deutsch;
	private static Map<String, String> material;

	private Namen() {
	}

	private static void lade() {
		if (deutsch != null) return;
		Map<String, String> d = new HashMap<>();
		Map<String, String> m = new HashMap<>();
		JsonObject texte = new JsonObject();
		var datei = Minecraft.getInstance().getResourceManager().getResource(Identifier.withDefaultNamespace("lang/de_de.json"));
		if (datei.isPresent()) {
			try (Reader r = datei.get().openAsReader()) {
				texte = JsonParser.parseReader(r).getAsJsonObject();
			} catch (Exception e) {
				LagerMod.LOG.error("Deutsche Warennamen fehlen", e);
			}
		}
		for (Item i : BuiltInRegistries.ITEM) {
			String id = BuiltInRegistries.ITEM.getKey(i).getPath().toUpperCase(Locale.ROOT);
			String schluessel = i.getDescriptionId();
			String name = texte.has(schluessel) ? texte.get(schluessel).getAsString() : new ItemStack(i).getHoverName().getString();
			d.put(id, name);
			m.putIfAbsent(name.toLowerCase(Locale.ROOT), id);
		}
		deutsch = d;
		material = m;
	}

	static String name(String id) {
		lade();
		return deutsch.getOrDefault(id, id);
	}

	/** OAK_LOG zu „Eichenstamm“, sonst null. */
	static String material(String name) {
		lade();
		return material.get(name.strip().toLowerCase(Locale.ROOT));
	}

	/** Passt der Suchtext zum deutschen Namen, zum Namen im Spiel oder zur englischen Kennung? */
	static boolean passt(String id, String suche) {
		return name(id).toLowerCase(Locale.ROOT).contains(suche) || id.toLowerCase(Locale.ROOT).replace('_', ' ').contains(suche);
	}
}
