# Dagcirkel (jopappwearos)

Een Wear OS-app die je dag laat zien als een 24-uursklok. Elke afspraak is een gekleurde
boog op de ring, en de witte wijzer geeft aan hoe laat het nu is.

Deze eerste versie gebruikt nog **test-afspraken** (zie `AgendaEvent.kt`). Je echte agenda
koppelen is de volgende stap.

## Bediening

- **Draaiknop / draaiende rand:** door de afspraken bladeren.
- **Tikken op een boog:** die afspraak selecteren.
- **Tikken ergens anders:** naar de volgende afspraak.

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
| `AgendaDial.kt` | Tekent de 24-uursring, de afspraken, de uurstreepjes en de wijzer |
| `AgendaEvent.kt` | Het model van een afspraak en de test-afspraken |
