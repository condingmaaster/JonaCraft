# Testliste für Jona — was in diesem Stand neu ist und worauf du achten sollst

Stand: Zweig `agent/solo-shift-1` (PR #7). Alles hier ist gebaut und auf einem Server ohne Fenster geprüft, **nichts davon wurde in einem Client gesehen**. Bitte schau vor allem auf Aussehen, Gefühl und Verständlichkeit. Fund-Notizen gern direkt in den Chat.

Zum Starten: die dreizehn JARs aus der Zip in `mods/` (mit Fabric API für 1.21.1), neue Welt, Weltentyp „JonaCraft: Hochland“. Test-Gegenstände findest du im Kreativmenü (Reiter JonaCraft, Zutaten, Redstone).

## Kurz-Check, 10 Minuten
1. Beim ersten Beitritt liegt ein Buch „JonaCraft Guide“ im Inventar (`/jonacraft guide` gibt ein neues). Passen die neun Seiten, ist etwas unverständlich?
2. `/jonacraft season` zeigt die Jahreszeit. Einstellungen: Mod Menu, Einträge „Jahreszeiten“ und „Tage pro Jahreszeit“ (Neustart nötig).
3. `/jonacraft skills` zeigt Sammeln, Ackerbau, Kampf, Ausdauer (Sprinten). Stein mit Spitzhacke abbauen, reifen Weizen ernten, Monster töten: kommt die Meldung bei einem Stufenaufstieg?

## Maschinen
- **Eisen-, Kupfer-, Goldplatte:** in der Schneckenpresse aus Barren (2 → 3). Brauchen Kraft 6. Damit gibt es neun neue Rezepte (Eimer, Trichter, Kessel, Schienen, Schere, Blitzableiter, Fernrohr, Antriebsschienen, Uhr).
- **Windrotor:** Bretter + Eisenplatten + Welle. Auf einem hohen Berg aufstellen, Welle oder Maschine an eine Seite der Achse. Rechtsklick mit leerer Hand: Kraft, Wind, freie Felder. Drehen sich die Flügel? Sieht das Modell brauchbar aus (ist ein Platzhalter)?
- **Strom:** Generator (an eine Wellenleitung), Kupferkabel (wächst Arme zu Nachbarn), Elektromotor, Batterie. Rechtsklick zeigt Werte. Ein Elektromotor mit 8 Einheiten treibt eine Schneckenpresse. Schau, ob die Kabel gut aussehen und die Texte verständlich sind.
- **Mechanischer Ernter:** Eisenplatten, Eisenhacke, Bretter, Welle. Kraft 4 über eine Welle an der Seite; erntet und pflanzt neu im 5x5-Feld drei Blöcke vor sich (Weizen, Karotten, Kartoffeln, Rote Bete). Kiste darüber oder darunter fängt die Ernte auf.
- **Programmierbare Steuerung** (Redstone-Reiter): Buch und Feder auf den Block benutzen. Beispiel für Seite 1: `if in("north") > 0 then out("up", 15) else out("up", 0) end`. Fehler werden mit Zeilennummer gemeldet.

## Tiere
Wilde Wölfe und Hirsche: Fleisch (Wolf) oder Apfel/Beeren (Hirsch) in die Hand nehmen und Rechtsklick. Grüne Funken = Vertrauen steigt, die Tiere lassen dich nach und nach näher heran. Sie zu schlagen setzt das zurück.

## Was ich mir von dir wünsche
- Bildrate im Hochland: F3 drücken, Wert notieren, dazu die Sichtweite.
- Wirkt etwas zu stark oder zu schwach (Jahreszeiten-Tempo, Wachstum im Winter, Windkraft nach Höhe, Fertigkeits-Boni)? Die Zahlen sind Schätzungen und stehen in `docs/DEVELOPMENT_STATUS.md`.
- Alles, was komisch aussieht oder sich falsch anfühlt.
