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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.Deflater;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;

/** Alles, was die Mod sich merkt, getrennt nach Server. Kisten kommen nur hinein, wenn der Spieler sie selbst ausgewählt hat. */
public final class Lager {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
	private static final long PAUSE = 10000;

	private static final class Datei {
		boolean rahmen = true;
		boolean oeffnen;
		boolean schnell = true;
		boolean melden = true;
		boolean tipps = true;
		Map<String, List<Kiste>> server = new LinkedHashMap<>();
		Map<String, Auftragsbuch> auftraege = new LinkedHashMap<>();
		Map<String, Kasse> kasse = new LinkedHashMap<>();
	}

	private final Path pfad;
	private final ExecutorService schreiber = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "OPSUCHT Lager speichern");
		t.setDaemon(true);
		return t;
	});
	private Datei daten = new Datei();
	private String server = "";
	private List<Kiste> kisten = new ArrayList<>();
	private final Map<String, Map<Long, Kiste>> index = new HashMap<>();
	private Kiste ender;
	private boolean ungespeichert;
	private long gespeichertUm;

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

	// ---- Speichern ----

	void merke() {
		ungespeichert = true;
	}

	/** Schreibt im Hintergrund und höchstens alle zehn Sekunden, damit das Spiel auch bei tausenden Kisten nicht ruckelt. */
	public void speichere(boolean gleich) {
		long jetzt = System.currentTimeMillis();
		if (!ungespeichert || !gleich && jetzt - gespeichertUm < PAUSE) return;
		ungespeichert = false;
		gespeichertUm = jetzt;
		Datei d = new Datei();
		d.rahmen = daten.rahmen;
		d.oeffnen = daten.oeffnen;
		d.schnell = daten.schnell;
		d.melden = daten.melden;
		d.tipps = daten.tipps;
		daten.server.forEach((n, l) -> {
			List<Kiste> neu = new ArrayList<>(l.size());
			for (Kiste k : l) neu.add(k.kopie());
			d.server.put(n, neu);
		});
		// Die beiden sind klein, die dürfen gleich als Text kopiert werden
		daten.auftraege.forEach((n, a) -> d.auftraege.put(n, GSON.fromJson(GSON.toJson(a), Auftragsbuch.class)));
		daten.kasse.forEach((n, k) -> d.kasse.put(n, GSON.fromJson(GSON.toJson(k), Kasse.class)));
		if (schreiber.isShutdown()) schreibe(d);
		else schreiber.execute(() -> schreibe(d));
	}

	private void schreibe(Datei d) {
		try {
			Files.createDirectories(pfad.getParent());
			Path neu = pfad.resolveSibling(pfad.getFileName() + ".neu");
			try (Writer w = Files.newBufferedWriter(neu, StandardCharsets.UTF_8)) {
				GSON.toJson(d, w);
			}
			Files.move(neu, pfad, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LagerMod.LOG.error("Lager konnte nicht gespeichert werden", e);
		}
	}

	/** Beim Beenden: letzten Stand schreiben und darauf warten. */
	public void beende() {
		speichere(true);
		schreiber.shutdown();
		try {
			if (!schreiber.awaitTermination(10, TimeUnit.SECONDS)) LagerMod.LOG.error("Speichern dauert zu lange");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	// ---- Kisten ----

	public void server(String name) {
		server = name;
		kisten = daten.server.computeIfAbsent(name, s -> new ArrayList<>());
		index.clear();
		ender = null;
		for (Kiste k : kisten) {
			if (k.waren == null) k.waren = Map.of();
			if (k.besonderes == null) k.besonderes = Map.of();
			trageEin(k);
		}
	}

	private void trageEin(Kiste k) {
		if (k.ender) ender = k;
		else for (int[] b : k.bloecke) index.computeIfAbsent(k.welt, w -> new HashMap<>()).put(BlockPos.asLong(b[0], b[1], b[2]), k);
	}

	private void trageAus(Kiste k) {
		if (k.ender) ender = null;
		else for (int[] b : k.bloecke) index.getOrDefault(k.welt, new HashMap<>()).remove(BlockPos.asLong(b[0], b[1], b[2]), k);
	}

	public List<Kiste> kisten() {
		return kisten;
	}

	public Kiste suche(Ort ort) {
		if (ort == null) return null;
		if (ort.ender()) return ender;
		Map<Long, Kiste> i = index.get(ort.welt());
		if (i != null) for (BlockPos p : ort.bloecke()) {
			Kiste k = i.get(p.asLong());
			if (k != null) return k;
		}
		return null;
	}

	public Kiste markiere(Ort ort) {
		Kiste k = suche(ort);
		if (k == null) {
			k = new Kiste();
			k.setzeOrt(ort);
			kisten.add(k);
			trageEin(k);
			merke();
		}
		return k;
	}

	public boolean entferne(Kiste k) {
		if (!kisten.remove(k)) return false;
		trageAus(k);
		merke();
		return true;
	}

	/** Neuen Inhalt eintragen. */
	public void setze(Ort ort, Zaehler z) {
		Kiste k = suche(ort);
		if (k == null) return;
		if (!ort.ender() && k.bloecke.size() != ort.bloecke().size()) {
			// Aus zwei einzelnen Kisten wurde eine Doppelkiste oder umgekehrt: nicht doppelt zählen
			for (BlockPos p : ort.bloecke()) {
				Kiste x = index.getOrDefault(ort.welt(), Map.of()).get(p.asLong());
				if (x != null && x != k) entferne(x);
			}
			trageAus(k);
			k.setzeOrt(ort);
			trageEin(k);
		}
		if (!k.waren.equals(z.waren)) k.waren = new TreeMap<>(z.waren);
		if (!k.besonderes.equals(z.besonderes)) k.besonderes = new TreeMap<>(z.besonderes);
		k.zeit = System.currentTimeMillis();
		merke();
	}

	/** Ein Block einer ausgewählten Kiste wurde abgebaut. */
	public Kiste blockWeg(String welt, BlockPos pos) {
		Kiste k = index.getOrDefault(welt, Map.of()).get(pos.asLong());
		if (k == null) return null;
		trageAus(k);
		List<int[]> rest = new ArrayList<>(k.bloecke);
		rest.removeIf(b -> b[0] == pos.getX() && b[1] == pos.getY() && b[2] == pos.getZ());
		k.bloecke = rest;
		k.zeit = 0;
		k.waren = Map.of();
		k.besonderes = Map.of();
		if (rest.isEmpty()) kisten.remove(k);
		else trageEin(k);
		merke();
		return k;
	}

	public void leere() {
		kisten.clear();
		index.clear();
		ender = null;
		merke();
	}

	public long ungeoeffnet() {
		long n = 0;
		for (Kiste k : kisten) if (k.zeit == 0) n++;
		return n;
	}

	public Map<String, Long> summe(boolean besonderes) {
		Map<String, Long> s = new TreeMap<>();
		for (Kiste k : kisten) (besonderes ? k.besonderes : k.waren).forEach((n, v) -> s.merge(n, v, Long::sum));
		return s;
	}

	// ---- Aufträge, Kasse, Schalter ----

	public Auftragsbuch auftraege() {
		return daten.auftraege.computeIfAbsent(server, s -> new Auftragsbuch());
	}

	public Kasse kasse() {
		return daten.kasse.computeIfAbsent(server, s -> new Kasse());
	}

	public boolean rahmen() {
		return daten.rahmen;
	}

	public boolean oeffnen() {
		return daten.oeffnen;
	}

	public boolean schnell() {
		return daten.schnell;
	}

	public boolean melden() {
		return daten.melden;
	}

	public boolean tipps() {
		return daten.tipps;
	}

	/** Schalter umlegen und neuen Stand zurückgeben. */
	public boolean schalte(String name) {
		boolean an = switch (name) {
			case "rahmen" -> daten.rahmen = !daten.rahmen;
			case "browser" -> daten.oeffnen = !daten.oeffnen;
			case "schnell" -> daten.schnell = !daten.schnell;
			case "melden" -> daten.melden = !daten.melden;
			case "tipps" -> daten.tipps = !daten.tipps;
			default -> throw new IllegalArgumentException(name);
		};
		merke();
		return an;
	}

	// ---- Webseite ----

	/** Text für die Webseite: Waren, Aufträge und Tagessummen. Keine Koordinaten und keine Spielernamen. */
	public String export() {
		JsonObject o = new JsonObject();
		o.addProperty("typ", "opsucht-lager");
		o.addProperty("v", 2);
		o.addProperty("zeit", System.currentTimeMillis());
		o.addProperty("kisten", kisten.size());
		o.addProperty("offen", ungeoeffnet());
		o.add("waren", GSON.toJsonTree(summe(false)));
		o.add("besonderes", GSON.toJsonTree(summe(true)));
		JsonArray a = new JsonArray();
		for (Auftragsbuch.Auftrag x : auftraege().liste()) {
			JsonObject j = new JsonObject();
			j.addProperty("verkauf", x.verkauf);
			j.addProperty("ware", x.ware);
			if (x.material != null) j.addProperty("material", x.material);
			j.addProperty("menge", x.menge);
			j.addProperty("rest", x.rest);
			j.addProperty("preis", x.preis);
			j.addProperty("zeit", x.zeit);
			j.addProperty("fertig", x.fertig);
			a.add(j);
		}
		o.add("auftraege", a);
		o.add("kasse", GSON.toJsonTree(kasse().tage()));
		if (kasse().konto() >= 0) {
			o.addProperty("konto", kasse().konto());
			o.addProperty("kontoZeit", kasse().kontoUm());
		}
		return GSON.toJson(o);
	}

	/** Klein gepackt für die Adresse der Webseite. Alles hinter dem # bleibt im Browser. */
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
