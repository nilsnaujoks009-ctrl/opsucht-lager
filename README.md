# OPSUCHT Lager

Kleine Fabric-Mod für **Minecraft 1.21.11**: Du wählst deine Kisten aus, die Mod merkt sich, was drin ist, behält deine Marktaufträge im Blick und bringt alles auf die Webseite.

## Bedienung

- **K** schaltet das Auswählen an und aus. Solange es an ist:
  - **Linksklick** wählt jede Kiste aus, die du triffst. Abgebaut wird dabei nichts. **Schleichen + Linksklick** nimmt eine Kiste wieder heraus.
  - **Rechtsklick** liest eine ausgewählte Kiste ein, ohne dass ihr Fenster aufgeht.
  - Beide Tasten kannst du gedrückt halten und über die Kisten ziehen, auch gleichzeitig. Schleichen dabei loslassen.
- Türkis heißt noch nie geöffnet, orange gezählt, grün gerade eben eingelesen.
- Öffnest du eine ausgewählte Kiste ganz normal, zählt die Mod alles mit, was du herausnimmst oder hineinlegst.
- **J** kopiert den Stand **aller** ausgewählten Kisten. Die offene Webseite übernimmt ihn, sobald du zu ihr wechselst.

| Befehl | macht |
|---|---|
| `/oplager` | Übersicht im Chat |
| `/oplager suche eiche` | zeigt, wo etwas liegt, und lässt die Kisten eine Minute lang pink leuchten |
| `/oplager auftraege` | deine Marktaufträge und ob du noch vorne bist |
| `/oplager tipps` | sucht Waren, die gerade deutlich teurer gehandelt werden als sonst |
| `/oplager kisten` | die zehn nächsten Kisten |
| `/oplager schalter …` | `rahmen`, `browser`, `schnell`, `melden` und `tipps` an oder aus |

Die Mod liest dafür die Meldungen mit, die OPSUCHT dir in den Chat schreibt, und holt die öffentlichen Marktpreise von `api.opsucht.net`. Aufträge kennt sie erst ab dem Moment, in dem du sie mit installierter Mod erstellst.

## Was die Mod nicht tut

Sie klickt nichts, kauft und verkauft nichts, verschiebt nichts und öffnet nichts von selbst. Jede Kiste musst du selbst anklicken. Den Inhalt einer Kiste verrät der Server nur beim Öffnen. Hat jemand anderes etwas herausgenommen, etwa ein Kunde oder ein Trichter, musst du sie noch einmal einlesen. Das Leuchten ist nur dort zu sehen, wo auch die Kiste zu sehen ist.

## Installieren

1. [opsucht-lager.jar herunterladen](https://github.com/nilsnaujoks009-ctrl/opsucht-lager/raw/ergebnis/opsucht-lager.jar). Eine ältere Version vorher aus dem Profil löschen.
2. Im NoRisk Launcher ein Profil mit **1.21.11** und **Fabric** öffnen und die Datei unter Inhalte, Mods ins Fenster ziehen. In anderen Launchern kommt sie in den Ordner `mods`.
3. Spiel starten. Fabric API wird benötigt.

Gespeichert wird in `config/opsucht-lager/lager.json`.

Inoffiziell, nicht von OPSUCHT. Laut Regelwerk sind nicht genannte Mods nur erlaubt, wenn sie keinen unfairen Vorteil bringen. Besonders das Einlesen ohne Fenster solltest du vorher beim Support erfragen. Abschalten kannst du es mit `/oplager schalter schnell`.
