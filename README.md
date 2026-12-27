# OPSUCHT Lager

Kleine Fabric-Mod für **Minecraft 1.21.11**: Du wählst deine Kisten aus, die Mod merkt sich, was drin ist, und bringt es auf Tastendruck auf die Webseite.

## Bedienung

- **K** schaltet das Auswählen an und aus. Solange es an ist, wählt der **Linksklick** jede Kiste aus, die du triffst. Gedrückt halten und drüberziehen geht auch, abgebaut wird dabei nichts. **Schleichen + Linksklick** nimmt eine Kiste wieder heraus.
- Öffne jede neue Kiste **einmal**. Bis dahin leuchtet sie türkis, danach orange.
- Ab dann zählt die Mod alles mit, was du selbst herausnimmst oder hineinlegst.
- **J** lädt **alle** ausgewählten Kisten auf die Webseite hoch, egal wo du stehst.

Die Auswahl bleibt gespeichert, auch nach einem Neustart. `/oplager` zeigt alles im Chat, `/oplager kisten` listet die Kisten, `/oplager rahmen` schaltet das Leuchten um, `/oplager browser` legt fest, ob J die Webseite öffnet oder nur kopiert.

## Was die Mod nicht tut

Sie öffnet keine Kisten, klickt nichts, verschiebt nichts und schickt nichts an den Server. Den Inhalt einer Kiste verrät der Server nur beim Öffnen. Hat jemand anderes etwas herausgenommen, etwa ein Kunde oder ein Trichter, musst du die Kiste einmal öffnen. Das Leuchten ist nur dort zu sehen, wo auch die Kiste zu sehen ist.

## Installieren

1. [opsucht-lager.jar herunterladen](https://github.com/nilsnaujoks009-ctrl/opsucht-lager/raw/ergebnis/opsucht-lager.jar). Eine ältere Version vorher aus dem Profil löschen.
2. Im NoRisk Launcher ein Profil mit **1.21.11** und **Fabric** öffnen und die Datei unter Inhalte, Mods ins Fenster ziehen. In anderen Launchern kommt sie in den Ordner `mods`.
3. Spiel starten. Fabric API wird benötigt.

Gespeichert wird in `config/opsucht-lager/lager.json`.

Inoffiziell, nicht von OPSUCHT. Laut Regelwerk sind nicht genannte Mods nur erlaubt, wenn sie keinen unfairen Vorteil bringen. Frag im Zweifel den Support.
