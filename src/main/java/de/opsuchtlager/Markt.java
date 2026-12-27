package de.opsuchtlager;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Holt die öffentlichen Marktpreise von OPSUCHT. Es werden keine eigenen Daten verschickt. */
public final class Markt {
	/** Im Test austauschbar. */
	public static String api = "https://api.opsucht.net";
	public static final long TAKT = 60000;

	/** Eine Ware, die gerade deutlich teurer gehandelt wird als im Monatsschnitt. */
	public record Tipp(String material, long menge, double prozent) {
	}

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
	private final ExecutorService hintergrund = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "OPSUCHT Lager Markt");
		t.setDaemon(true);
		return t;
	});
	private volatile Map<String, double[]> preise = Map.of();
	private long geholtUm;

	/** Material zu [bestes Kaufgebot, günstigstes Verkaufsangebot]. Fehlt eine Seite, steht dort NaN. */
	public Map<String, double[]> preise() {
		return preise;
	}

	public void hole(long jetzt, Runnable danach) {
		if (jetzt - geholtUm < TAKT) return;
		geholtUm = jetzt;
		hintergrund.execute(() -> {
			try {
				preise = lies(JsonParser.parseString(frage("/market/prices")).getAsJsonObject());
				danach.run();
			} catch (Exception e) {
				LagerMod.LOG.warn("Marktpreise nicht erreichbar: {}", e.toString());
			}
		});
	}

	/** Nach einem neuen Auftrag schon in fünf Sekunden wieder nachsehen, bei 0 sofort. */
	public void bald(long jetzt) {
		geholtUm = jetzt == 0 ? 0 : jetzt - TAKT + 5000;
	}

	private String frage(String pfad) throws Exception {
		HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(api + pfad)).timeout(Duration.ofSeconds(20))
				.header("User-Agent", "opsucht-lager-mod").GET().build(), HttpResponse.BodyHandlers.ofString());
		if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode());
		return r.body();
	}

	static Map<String, double[]> lies(JsonObject gruppen) {
		Map<String, double[]> aus = new HashMap<>();
		for (Map.Entry<String, JsonElement> g : gruppen.entrySet()) {
			if (!g.getValue().isJsonObject()) continue;
			for (Map.Entry<String, JsonElement> w : g.getValue().getAsJsonObject().entrySet()) {
				if (!w.getValue().isJsonArray()) continue;
				List<Double> a = seite(w.getValue().getAsJsonArray(), "BUY");
				List<Double> b = seite(w.getValue().getAsJsonArray(), "SELL");
				// Die Schnittstelle benennt die Seiten aus Sicht des Klickenden: Die teurere Seite sind immer die Verkaufsangebote
				boolean gedreht = !a.isEmpty() && !b.isEmpty() ? a.stream().mapToDouble(x -> x).average().orElse(0) > b.stream().mapToDouble(x -> x).average().orElse(0) : true;
				List<Double> hoch = gedreht ? a : b;
				List<Double> tief = gedreht ? b : a;
				if (hoch.isEmpty() && tief.isEmpty()) continue;
				aus.put(w.getKey(), new double[] {tief.stream().mapToDouble(x -> x).max().orElse(Double.NaN), hoch.stream().mapToDouble(x -> x).min().orElse(Double.NaN)});
			}
		}
		return aus;
	}

	private static List<Double> seite(JsonArray a, String name) {
		List<Double> aus = new ArrayList<>();
		for (JsonElement e : a) {
			JsonObject o = e.getAsJsonObject();
			if (name.equalsIgnoreCase(o.get("orderSide").getAsString()) && o.get("price").getAsDouble() > 0 && o.get("activeOrders").getAsDouble() > 0) aus.add(o.get("price").getAsDouble());
		}
		return aus;
	}

	/** Prüft die wertvollsten Waren nacheinander und mit Pause, damit die Schnittstelle geschont wird. */
	public void tipps(Map<String, Long> waren, Consumer<List<Tipp>> danach) {
		Map<String, double[]> p = preise;
		List<Map.Entry<String, Long>> l = waren.entrySet().stream().filter(e -> p.containsKey(e.getKey()) && !Double.isNaN(p.get(e.getKey())[1]))
				.sorted(Comparator.comparingDouble((Map.Entry<String, Long> e) -> -p.get(e.getKey())[1] * e.getValue())).limit(15).toList();
		if (l.isEmpty()) return;
		hintergrund.execute(() -> {
			List<Tipp> aus = new ArrayList<>();
			for (Map.Entry<String, Long> e : l) {
				try {
					double q = teurer(JsonParser.parseString(frage("/market/history/" + e.getKey())).getAsJsonObject(), LocalDateTime.now(ZoneId.of("Europe/Berlin")));
					if (q >= 20) aus.add(new Tipp(e.getKey(), e.getValue(), q));
					Thread.sleep(api.startsWith("https") ? 700 : 0);
				} catch (InterruptedException x) {
					Thread.currentThread().interrupt();
					return;
				} catch (Exception x) {
					LagerMod.LOG.debug("Kein Verlauf für {}", e.getKey(), x);
				}
			}
			danach.accept(aus);
		});
	}

	/** Wie viel Prozent über dem Monatsschnitt in den letzten Stunden gehandelt wurde. */
	static double teurer(JsonObject verlauf, LocalDateTime jetzt) {
		double[] kurz = schnitt(verlauf.getAsJsonArray("HOURLY"), jetzt.minusHours(4));
		double[] lang = schnitt(verlauf.getAsJsonArray("DAILY"), jetzt.minusDays(31));
		return kurz[1] < 5 || lang[1] < 50 || lang[0] <= 0 ? 0 : (kurz[0] / lang[0] - 1) * 100;
	}

	/** [nach Menge gewichteter Durchschnittspreis, Zahl der Käufe] seit einem Zeitpunkt. */
	private static double[] schnitt(JsonArray a, LocalDateTime seit) {
		double summe = 0;
		double menge = 0;
		double kaeufe = 0;
		if (a != null) for (JsonElement e : a) {
			JsonObject o = e.getAsJsonObject();
			String t = o.get("timestamp").getAsString();
			if (LocalDateTime.parse(t.length() > 19 ? t.substring(0, 19) : t).isBefore(seit)) continue;
			double n = o.get("items").getAsDouble();
			summe += o.get("avgPrice").getAsDouble() * n;
			menge += n;
			kaeufe += o.get("transactions").getAsDouble();
		}
		return new double[] {menge > 0 ? summe / menge : 0, kaeufe};
	}
}
