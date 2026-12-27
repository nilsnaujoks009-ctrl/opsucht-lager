package de.opsuchtlager;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.Deflater;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;

/** Alle markierten Kisten, getrennt nach Server. Es kommt nur etwas hinein, das der Spieler selbst markiert hat. */
public final class Lager {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	private static final class Datei {
		boolean rahmen = true;
		boolean browser = true;
		Map<String, List<Kiste>> server = new LinkedHashMap<>();
	}

	private final Path pfad;
	private Datei daten = new Datei();
	private String server = "";
	private boolean ungespeichert;

	public Lager(Path pfad) {
		this.pfad = pfad;
	}

	public void lade() {
		if (!Files.exists(pfad)) return;
		try (Reader r = Files.newBufferedReader(pfad, StandardCharsets.UTF_8)) {
			Datei d = GSON.fromJson(r, Datei.class);
			if (d != null && d.server != null) daten = d;
		} catch (Exception e) {
			// Kaputte Datei nicht überschreiben, sondern zur Seite legen
			LagerMod.LOG.error("Lager konnte nicht gelesen werden", e);
			try {
				Files.move(pfad, pfad.resolveSibling("lager-defekt-" + System.currentTimeMillis() + ".json"));
			} catch (IOException ignored) {
				LagerMod.LOG.error("Defekte Datei konnte nicht umbenannt werden");
			}
		}
	}

	/** Beim schnellen Markieren wird erst gespeichert, wenn die Maustaste los ist. */
	public void speichereWennNoetig() {
		if (ungespeichert) speichere();
	}

	public void speichere() {
		ungespeichert = false;
		try {
			Files.createDirectories(pfad.getParent());
			Path neu = pfad.resolveSibling(pfad.getFileName() + ".neu");
			try (Writer w = Files.newBufferedWriter(neu, StandardCharsets.UTF_8)) {
				GSON.toJson(daten, w);
			}
			Files.move(neu, pfad, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LagerMod.LOG.error("Lager konnte nicht gespeichert werden", e);
		}
	}

	public void server(String name) {
		server = name;
	}

	public List<Kiste> kisten() {
		return daten.server.getOrDefault(server, List.of());
	}

	public Kiste suche(Ort ort) {
		if (ort == null) return null;
		for (Kiste k : kisten()) if (k.trifft(ort)) return k;
		return null;
	}

	public Kiste markiere(Ort ort) {
		Kiste k = suche(ort);
		if (k == null) {
			k = new Kiste();
			k.setzeOrt(ort);
			daten.server.computeIfAbsent(server, s -> new ArrayList<>()).add(k);
			ungespeichert = true;
		}
		return k;
	}

	public boolean entferne(Kiste k) {
		boolean weg = !kisten().isEmpty() && kisten().remove(k);
		if (weg) ungespeichert = true;
		return weg;
	}

	/** Neuen Inhalt eintragen. Gibt true zurück, wenn sich etwas geändert hat. */
	public boolean setze(Ort ort, Zaehler z) {
		Kiste k = suche(ort);
		if (k == null) return false;
		boolean neu = k.zeit == 0 || !k.waren.equals(z.waren) || !k.besonderes.equals(z.besonderes) || k.bloecke.size() != ort.bloecke().size();
		k.setzeOrt(ort);
		k.waren = new TreeMap<>(z.waren);
		k.besonderes = new TreeMap<>(z.besonderes);
		k.zeit = System.currentTimeMillis();
		// Aus zwei einzelnen Kisten wurde eine Doppelkiste: nicht doppelt zählen
		if (!ort.ender()) neu |= kisten().removeIf(x -> x != k && x.trifft(ort));
		return neu;
	}

	/** Ein Block einer markierten Kiste wurde abgebaut. */
	public Kiste blockWeg(String welt, BlockPos pos) {
		for (Kiste k : new ArrayList<>(kisten())) {
			if (k.ender || !k.welt.equals(welt) || !k.hat(pos)) continue;
			k.bloecke.removeIf(b -> b[0] == pos.getX() && b[1] == pos.getY() && b[2] == pos.getZ());
			k.zeit = 0;
			k.waren.clear();
			k.besonderes.clear();
			if (k.bloecke.isEmpty()) kisten().remove(k);
			speichere();
			return k;
		}
		return null;
	}

	public void leere() {
		daten.server.remove(server);
		speichere();
	}

	public boolean rahmen() {
		return daten.rahmen;
	}

	public boolean rahmenUmschalten() {
		daten.rahmen = !daten.rahmen;
		speichere();
		return daten.rahmen;
	}

	public boolean browser() {
		return daten.browser;
	}

	public boolean browserUmschalten() {
		daten.browser = !daten.browser;
		speichere();
		return daten.browser;
	}

	public long ungeoeffnet() {
		return kisten().stream().filter(k -> k.zeit == 0).count();
	}

	public Map<String, Long> summe(boolean besonderes) {
		Map<String, Long> s = new TreeMap<>();
		for (Kiste k : kisten()) (besonderes ? k.besonderes : k.waren).forEach((n, v) -> s.merge(n, v, Long::sum));
		return s;
	}

	/** Text für die Webseite: nur Namen und Mengen, keine Koordinaten und kein Spielername. */
	public String export() {
		JsonObject o = new JsonObject();
		o.addProperty("typ", "opsucht-lager");
		o.addProperty("v", 1);
		o.addProperty("zeit", System.currentTimeMillis());
		o.addProperty("kisten", kisten().size());
		o.addProperty("offen", ungeoeffnet());
		o.add("waren", GSON.toJsonTree(summe(false)));
		o.add("besonderes", GSON.toJsonTree(summe(true)));
		return GSON.toJson(o);
	}

	/** Das ganze Lager, klein gepackt für die Adresse der Webseite. Alles hinter dem # bleibt im Browser. */
	public static String packe(String text) {
		Deflater d = new Deflater(9, true);
		d.setInput(text.getBytes(StandardCharsets.UTF_8));
		d.finish();
		ByteArrayOutputStream aus = new ByteArrayOutputStream();
		byte[] puffer = new byte[4096];
		while (!d.finished()) aus.write(puffer, 0, d.deflate(puffer));
		d.end();
		return Base64.getUrlEncoder().withoutPadding().encodeToString(aus.toByteArray());
	}
}
