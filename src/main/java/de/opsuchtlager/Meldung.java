package de.opsuchtlager;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Eine Servermeldung von OPSUCHT, zerlegt. Die Muster stammen aus echten Spielprotokollen. Diese Klasse braucht kein Minecraft. */
public record Meldung(Art art, boolean verkauf, String ware, long menge, double betrag, double preis) {
	public enum Art { ERSTELLT, AUSGEFUEHRT, TEILWEISE, HINWEIS, VOLL, GELD, ITEMS, ITEMS_UND_GELD, ABGEBROCHEN, LOHN, BELOHNUNG, GEKAUFT, GEGEBEN, BEKOMMEN, KONTO, UNBEKANNT }

	private static final String VOR = "OPSUCHT » ";
	private static final String Z = "([0-9][0-9.]*(?:,[0-9]+)?)";
	private static final Pattern ERSTELLT = Pattern.compile("Erstelle (Verkaufsangebot|Kaufauftrag) für " + Z + "x (.+) mit dem Preis " + Z + "\\$ \\(Wert: " + Z + "\\$\\) pro Item\\.");
	private static final Pattern FERTIG = Pattern.compile("Dein (Verkaufsangebot|Kaufauftrag) (wurde erfolgreich|konnte nur teilweise) ausgeführt(?: werden)?!");
	private static final Pattern GELD = Pattern.compile("Du hast " + Z + "\\$ erhalten\\.");
	private static final Pattern ITEMS = Pattern.compile("Du hast " + Z + " Items? erhalten\\.");
	private static final Pattern BEIDES = Pattern.compile("Du hast " + Z + " Items? und " + Z + "\\$ erhalten\\.");
	private static final Pattern LOHN = Pattern.compile("Du hast deinen Lohn von " + Z + "\\$ erhalten!");
	private static final Pattern BELOHNUNG = Pattern.compile("Du hast deine tägliche Belohnung abgeholt und " + Z + "\\$ erhalten!");
	private static final Pattern GEKAUFT = Pattern.compile("Du hast " + Z + " (.+) von (\\S+) (?:für|zum Preis von) " + Z + "\\$ gekauft\\.");
	private static final Pattern GEGEBEN = Pattern.compile("Du hast (\\S+) " + Z + "\\$ (?:gegeben|überwiesen|gesendet)\\.?");
	private static final Pattern BEKOMMEN = Pattern.compile("(\\S+) hat dir " + Z + "\\$ (?:gegeben|überwiesen|gesendet)\\.?");
	private static final Pattern KONTO = Pattern.compile("Kontostand von (\\S+): " + Z + "\\$");

	/** Null, wenn die Zeile nicht vom Server stammt oder nichts mit Geld und Markt zu tun hat. */
	public static Meldung lies(String zeile) {
		String t = zeile.replaceAll("§.", "").strip();
		if (!t.startsWith(VOR)) return null;
		t = t.substring(VOR.length()).strip();
		Matcher m = ERSTELLT.matcher(t);
		if (m.matches()) return new Meldung(Art.ERSTELLT, m.group(1).startsWith("V"), m.group(3), (long) zahl(m.group(2)), zahl(m.group(5)), zahl(m.group(4)));
		m = FERTIG.matcher(t);
		if (m.matches()) return new Meldung(m.group(2).startsWith("w") ? Art.AUSGEFUEHRT : Art.TEILWEISE, m.group(1).startsWith("V"), "", 0, 0, 0);
		if (t.startsWith("Du kannst das Geld und/oder die Items im Markt")) return nur(Art.HINWEIS);
		if (t.startsWith("Einsammeln nicht möglich")) return nur(Art.VOLL);
		if (t.startsWith("Du hast den Auftrag abgebrochen")) return nur(Art.ABGEBROCHEN);
		if ((m = GELD.matcher(t)).matches()) return geld(Art.GELD, "", 0, m.group(1));
		if ((m = ITEMS.matcher(t)).matches()) return new Meldung(Art.ITEMS, false, "", (long) zahl(m.group(1)), 0, 0);
		if ((m = BEIDES.matcher(t)).matches()) return geld(Art.ITEMS_UND_GELD, "", (long) zahl(m.group(1)), m.group(2));
		if ((m = LOHN.matcher(t)).matches()) return geld(Art.LOHN, "", 0, m.group(1));
		if ((m = BELOHNUNG.matcher(t)).matches()) return geld(Art.BELOHNUNG, "", 0, m.group(1));
		if ((m = GEKAUFT.matcher(t)).matches()) return geld(Art.GEKAUFT, m.group(2), (long) zahl(m.group(1)), m.group(4));
		if ((m = GEGEBEN.matcher(t)).matches()) return geld(Art.GEGEBEN, m.group(1), 0, m.group(2));
		if ((m = BEKOMMEN.matcher(t)).matches()) return geld(Art.BEKOMMEN, m.group(1), 0, m.group(2));
		if ((m = KONTO.matcher(t)).matches()) return geld(Art.KONTO, m.group(1), 0, m.group(2));
		return t.contains("$") && t.matches("(?i).*\\b(du|dir|dein\\w*)\\b.*") ? new Meldung(Art.UNBEKANNT, false, t, 0, 0, 0) : null;
	}

	private static Meldung nur(Art a) {
		return new Meldung(a, false, "", 0, 0, 0);
	}

	private static Meldung geld(Art a, String ware, long menge, String betrag) {
		return new Meldung(a, false, ware, menge, zahl(betrag), 0);
	}

	static double zahl(String s) {
		return Double.parseDouble(s.replace(".", "").replace(',', '.'));
	}
}
