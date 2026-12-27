package de.opsuchtlager;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Führt mit, welche Marktaufträge laufen. Grundlage sind nur die Meldungen im Chat:
 * Erstellen nennt Ware, Menge und Preis, beim Abholen verrät der Betrag, welcher Auftrag es war.
 * Diese Klasse braucht kein Minecraft.
 */
public final class Auftragsbuch {
	/** Vom Verkauf gehen 5 % ab, beim Kauf nichts. Nachgerechnet an echten Verkäufen. */
	static final double NETTO = 0.95;

	public static final class Auftrag {
		public boolean verkauf;
		public String ware;
		public String material;
		public long menge;
		public long rest;
		public double preis;
		public long zeit;
		public boolean fertig;
	}

	/** Bestes Angebot ist besser als das eigene. */
	public record Hinweis(Auftrag auftrag, int anzahl, double bestes, double neu, double sofort) {
	}

	private final List<Auftrag> liste = new ArrayList<>();
	/** Ausgeführt, aber der Server nennt die Ware nicht und es kommen mehrere in Frage. */
	private int unklar;
	private final transient Deque<Auftrag> frisch = new ArrayDeque<>();
	private final transient Deque<Auftrag> sofort = new ArrayDeque<>();
	private transient long teilUm;
	private transient int abbruch;

	public List<Auftrag> liste() {
		return liste;
	}

	public int unklar() {
		return unklar;
	}

	public void entferne(Auftrag a) {
		liste.remove(a);
	}

	public void leere() {
		liste.clear();
		unklar = 0;
		abbruch = 0;
	}

	/** Gibt den Auftrag zurück, der gerade fertig geworden ist und abgeholt werden kann, sonst null. */
	public Auftrag verarbeite(Meldung m, long jetzt, UnaryOperator<String> material) {
		switch (m.art()) {
			case ERSTELLT -> {
				Auftrag a = new Auftrag();
				a.verkauf = m.verkauf();
				a.ware = m.ware();
				a.material = material.apply(m.ware());
				a.menge = a.rest = m.menge();
				a.preis = m.preis();
				a.zeit = jetzt;
				liste.add(a);
				frisch.add(a);
			}
			case AUSGEFUEHRT -> {
				Auftrag a = neuester(m.verkauf(), jetzt);
				if (a != null) {
					liste.remove(a);
					sofort.add(a);
					return null;
				}
				List<Auftrag> k = liste.stream().filter(x -> x.verkauf == m.verkauf() && !x.fertig).toList();
				if (k.isEmpty()) return null;
				Auftrag e = k.get(0);
				if (k.stream().allMatch(x -> x.ware.equals(e.ware) && x.preis == e.preis)) {
					e.fertig = true;
					return e;
				}
				unklar++;
			}
			case TEILWEISE -> {
				Auftrag a = neuester(m.verkauf(), jetzt);
				if (a != null) liste.remove(a);
				teilUm = jetzt;
			}
			case HINWEIS, VOLL -> {
				// Sofort ausgeführt, aber nicht ausgezahlt: liegt noch zum Abholen bereit
				Auftrag a = sofort.peekLast();
				if (a != null && jetzt - a.zeit < 3000) {
					sofort.removeLast();
					a.fertig = true;
					liste.add(a);
				}
			}
			case GELD -> geld(m.betrag(), jetzt);
			case ITEMS -> items(m.menge(), jetzt);
			case ITEMS_UND_GELD -> {
				if (liste.stream().anyMatch(x -> x.fertig)) liste.removeIf(x -> x.fertig);
				else geld(m.betrag(), jetzt);
				unklar = 0;
			}
			case ABGEBROCHEN -> {
				if (liste.size() == 1) liste.clear();
				else if (!liste.isEmpty()) abbruch++;
			}
			default -> {
			}
		}
		return null;
	}

	private Auftrag neuester(boolean verkauf, long jetzt) {
		frisch.removeIf(x -> jetzt - x.zeit > 3000 || !liste.contains(x));
		for (Iterator<Auftrag> it = frisch.iterator(); it.hasNext(); ) {
			Auftrag a = it.next();
			if (a.verkauf != verkauf) continue;
			it.remove();
			return a;
		}
		return null;
	}

	private void geld(double x, long jetzt) {
		sofort.removeIf(a -> jetzt - a.zeit > 6000);
		for (Auftrag a : sofort) {
			if (!a.verkauf || Math.abs(a.menge * a.preis * NETTO - x) > Math.max(1, x * 0.06)) continue;
			sofort.remove(a);
			return;
		}
		if (jetzt - teilUm < 3000) return;
		double tol = Math.max(0.35, x * 0.0003);
		if (abbruch > 0) for (Auftrag a : liste) if (!a.verkauf && Math.abs(a.rest * a.preis - x) <= tol) {
			abbruch--;
			liste.remove(a);
			return;
		}
		Auftrag gut = null;
		for (Auftrag a : liste) if (a.verkauf && Math.abs(a.rest * a.preis * NETTO - x) <= tol && (gut == null || a.fertig && !gut.fertig)) gut = a;
		if (gut != null) {
			abgeholt(gut);
			return;
		}
		// Teilmenge verkauft: Der Betrag muss ein Vielfaches des Stückpreises sein
		double fehler = tol;
		long stueck = 0;
		for (Auftrag a : liste) {
			double e = a.preis * NETTO;
			long k = Math.round(x / e);
			double f = Math.abs(k * e - x);
			if (!a.verkauf || k < 1 || k >= a.rest || f > fehler || e < 8 * tol) continue;
			gut = a;
			fehler = f;
			stueck = k;
		}
		if (gut != null) {
			gut.rest -= stueck;
			return;
		}
		List<Auftrag> fertige = liste.stream().filter(a -> a.verkauf && a.fertig).toList();
		if (fertige.size() == 1) abgeholt(fertige.get(0));
	}

	private void items(long n, long jetzt) {
		sofort.removeIf(a -> jetzt - a.zeit > 6000);
		for (Auftrag a : sofort) if (!a.verkauf && a.menge == n) {
			sofort.remove(a);
			return;
		}
		if (jetzt - teilUm < 3000) return;
		if (abbruch > 0) for (int i = liste.size() - 1; i >= 0; i--) if (liste.get(i).verkauf && liste.get(i).rest == n) {
			abbruch--;
			liste.remove(i);
			return;
		}
		Auftrag gut = null;
		for (Auftrag a : liste) if (!a.verkauf && a.rest == n && (gut == null || a.fertig && !gut.fertig)) gut = a;
		if (gut != null) {
			abgeholt(gut);
			return;
		}
		List<Auftrag> k = liste.stream().filter(a -> !a.verkauf && a.rest > n).toList();
		if (k.size() == 1) k.get(0).rest -= n;
	}

	private void abgeholt(Auftrag a) {
		if (!a.fertig && unklar > 0) unklar--;
		liste.remove(a);
	}

	/** Vergleicht mit den Live-Preisen. tief = bestes Kaufgebot, hoch = günstigstes Verkaufsangebot. */
	public List<Hinweis> pruefe(Map<String, double[]> preise) {
		List<Hinweis> aus = new ArrayList<>();
		for (Auftrag a : liste) {
			double[] p = a.material == null || a.fertig ? null : preise.get(a.material);
			if (p == null) continue;
			double bestes = a.verkauf ? p[1] : p[0];
			// Das beste Angebot kann auch ein eigenes sein: Sich selbst unterbietet niemand
			if (Double.isNaN(bestes) || liste.stream().anyMatch(x -> !x.fertig && x.verkauf == a.verkauf && a.material.equals(x.material)
					&& (a.verkauf ? bestes >= x.preis - 0.001 : bestes <= x.preis + 0.001))) continue;
			double neu = Math.round((a.verkauf ? bestes - 0.1 : bestes + 0.1) * 100) / 100d;
			int i = -1;
			for (int j = 0; j < aus.size(); j++) if (aus.get(j).auftrag.verkauf == a.verkauf && aus.get(j).auftrag.material.equals(a.material)) i = j;
			if (i < 0) aus.add(new Hinweis(a, 1, bestes, neu, p[0]));
			else aus.set(i, new Hinweis(aus.get(i).auftrag, aus.get(i).anzahl + 1, bestes, neu, p[0]));
		}
		return aus;
	}
}
