package de.opsuchtlager;

import java.util.Map;
import java.util.TreeMap;

/** Einnahmen und Ausgaben je Tag und Art, gezählt aus den Meldungen im Chat. Diese Klasse braucht kein Minecraft. */
public final class Kasse {
	/** Tag, dann Art, dann [Einnahmen, Ausgaben, Minuten]. */
	private final TreeMap<String, TreeMap<String, double[]>> tage = new TreeMap<>();
	private double konto = -1;
	private long kontoUm;

	public void verbuche(Meldung m, String tag, long jetzt, String spieler) {
		switch (m.art()) {
			case LOHN -> dazu(tag, "lohn", m.betrag(), 0, 1);
			case BELOHNUNG -> dazu(tag, "belohnung", m.betrag(), 0, 0);
			case GEKAUFT -> dazu(tag, "shop", 0, m.betrag(), 0);
			case GEGEBEN -> dazu(tag, "zahlung", 0, m.betrag(), 0);
			case BEKOMMEN -> dazu(tag, "zahlung", m.betrag(), 0, 0);
			case GELD, ITEMS_UND_GELD -> dazu(tag, "markt", m.betrag(), 0, 0);
			// Bei Kaufaufträgen zieht der Server das Geld schon beim Erstellen ab
			case ERSTELLT -> {
				if (!m.verkauf()) dazu(tag, "markt", 0, m.betrag(), 0);
			}
			case KONTO -> {
				if (m.ware().equalsIgnoreCase(spieler)) {
					konto = m.betrag();
					kontoUm = jetzt;
				}
			}
			default -> {
			}
		}
	}

	private void dazu(String tag, String art, double ein, double aus, double minuten) {
		double[] d = tage.computeIfAbsent(tag, t -> new TreeMap<>()).computeIfAbsent(art, a -> new double[3]);
		d[0] = Math.round((d[0] + ein) * 100) / 100d;
		d[1] = Math.round((d[1] + aus) * 100) / 100d;
		d[2] += minuten;
		while (tage.size() > 40) tage.pollFirstEntry();
	}

	public Map<String, TreeMap<String, double[]>> tage() {
		return tage;
	}

	public double konto() {
		return konto;
	}

	public long kontoUm() {
		return kontoUm;
	}
}
