# DMX Studio (Android)

Android-app voor DMX512-bediening via USB-OTG, met een testmodus zonder adapter.

## Functies
- 512 DMX-slots, verdeeld in banken van 16, met kanaalwaarde en percentage.
- Kanaalwaarde direct aanpassen, Zero en druk-en-houd Flash.
- USB-host apparaatdetectie, Android USB-toestemming en seriële instelling 250000 baud / 8N2.
- Instelbare output-refresh tussen 30 en 44 Hz.
- Demo / Loopback-uitvoer om bediening te testen zonder dongle.
- RGB-kleurbediening, opgeslagen kleurpresets en opalaan-lookinstellingen.
- Fixture-patches voor RGB, Dimmer-RGB, RGBAW en RGBWAUV.
- Scènes bewaren en volledig terugroepen.
- Blackout voor alle 512 kanalen.
- Presets, fixtures en scènes worden lokaal op het toestel opgeslagen.

## Projectstructuur
- `MainActivity.kt` — USB-host/permissies en Compose-schermen.
- `DmxCore.kt` — DMX-universe, fixture mapping, USB-output abstractie, Demo-output en opalaan-kleurmapping.
- `DmxViewModel.kt` — kanaalstatus, live frame-loop, fixtures, kleuren en scènes.
- `DmxPresetStore.kt` — lokale opslag van kleuren, fixtures en scènes.
- `.github/workflows/android.yml` — bouwt een debug-APK op GitHub Actions.

## Openen in Android Studio
1. Open Android Studio.
2. Kies **Get from VCS** en plak `https://github.com/jaxxcc496/dmx.git`.
3. Wacht tot Gradle Sync klaar is.
4. Kies een Android-telefoon of emulator en druk op **Run**.
5. Voor USB-DMX heb je een telefoon met USB-OTG-hostondersteuning en een compatibele USB-DMX-interface nodig.

## APK via GitHub
Open het tabblad **Actions**, kies de nieuwste geslaagde **Android APK**-workflow en download het artifact `DMX-Controller-debug`. Pak de ZIP uit en installeer de APK op je Android-toestel.

## Belangrijke adapter-opmerking
De huidige generieke USB-laag werkt met USB-serial drivers die raw DMX op 250 kbaud, 8N2 en break ondersteunen. Veel interfaces met een FTDI-chip gebruiken echter een specifiek protocol, en sommige USB-DMX-dongles genereren de DMX-break zelf of gebruiken een eigen firmwareprotocol. Een succesvolle USB-verbinding bewijst daarom niet dat de adapter DMX-signalen accepteert. Voor volledige ondersteuning van een specifieke interface moet het exacte merk en model bekend zijn en kan een aparte `DmxOutput`-implementatie nodig zijn.

De opalaan-look is een visuele kleurpreset/mapping naar beschikbare fixture-kanalen; een echt bewegend glanseffect hangt af van de fixture en de beschikbare kanalen. De huidige demo-modus simuleert frames lokaal en stuurt geen fysiek DMX-signaal uit.
