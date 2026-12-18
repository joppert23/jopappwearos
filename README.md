# Dagcirkel (jopappwearos)

Een Wear OS-app die je dag laat zien op een 12-uursklok. Elke afspraak is een gekleurde
boog op de ring, op dezelfde plek als waar de kleine wijzer dan staat. De ring toont 12 uur:
vandaag vanaf nu, op een andere dag vanaf de eerste afspraak. Blader je naar een afspraak
daarbuiten, dan schuift de ring mee.

De app leest je agenda op het horloge, die Wear OS vanaf je telefoon synchroniseert.
Lessen uit de **Somtoday agenda** (titel "lokaal - klassen - vak") worden herkend. Van een les
zie je het vak, het lokaal, de klassen en het lesuur.

**10 minuten voor het einde van elke les trilt het horloge**, ook als de app dicht is.

Onder de datum staat altijd welk lesuur (of welke pauze) het volgens het rooster is.

**Bij aankomst op school opent de app vanzelf**. Daarvoor moeten de coördinaten van de
school in `SchoolLocation.kt` staan, en de app moet locatie "altijd" mogen gebruiken.

Zonder toestemming voor de agenda toont de app voorbeeld-afspraken. In de emulator is de
agenda leeg, want daar is geen telefoon aan gekoppeld.

## Complicatie op je wijzerplaat

Dagcirkel biedt een complicatie **Lesuur**. Houd je wijzerplaat ingedrukt, kies **Aanpassen**,
tik op een vakje en kies **Dagcirkel → Lesuur**. Je ziet dan bijvoorbeeld `3e` boven `036`,
in de pauze het lokaal van je volgende les, en bij een tussenuur `vrij`.

## Bediening

- **Draaiknop / draaiende rand:** door je afspraken bladeren, tot 14 dagen vooruit. De ring
  toont dan die dag; bovenin staan dag, datum en weeknummer. Na 2 seconden springt hij terug naar nu.
- **Tikken op een boog:** die afspraak selecteren.
- **Tikken in het midden:** direct terug naar nu.
- **Lang indrukken:** test de trilling.

In het midden zie je de huidige tijd en de naam en tijden van de geselecteerde afspraak.

## Openen en draaien

1. Open deze map in **Android Studio** met *File → Open*.
2. Accepteer de vraag om de ontbrekende SDK te installeren. Het project gebruikt Android API 37.2.
3. Start een **Wear OS-emulator**, bijvoorbeeld *Wear OS Large Round*, of koppel je horloge
   via draadloze foutopsporing.
4. Druk op de groene ▶ *Run*-knop.

Vanaf de commandoregel bouw je met `./gradlew assembleDebug`. De APK komt dan in
`app/build/outputs/apk/debug/`.

## Code

| Bestand | Wat het doet |
|---|---|
| `MainActivity.kt` | Het scherm, de draaiknop en tikken, en de tekst in het midden |
| `AgendaDial.kt` | Tekent de 12-uursring, de afspraken, de uurstreepjes en de wijzer |
| `AgendaEvent.kt` | Het model van een afspraak en de voorbeeld-afspraken |
| `CalendarRepository.kt` | Leest de afspraken uit de agenda op het horloge |
| `Lesson.kt` | Herkent lessen uit de Somtoday-agenda (lokaal, klassen, vak) |
| `Lesrooster.kt` | De lestijden: het lesuur van een les, en het huidige lesuur |
| `LessonReminders.kt` | De trilling 10 minuten voor het einde van een les |
| `LesuurComplication.kt` | Complicatie "Lesuur" voor op je wijzerplaat (lesuur, lokaal, pauze) |
| `SchoolLocation.kt` | De app openen bij aankomst op school. **Hier staan de coördinaten van school** |
