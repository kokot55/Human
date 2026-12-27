# HUMAN × AI Brain Bridge

Nativní Java/Android prototyp českého offline-first hlasového asistenta.

## Co je v repozitáři

- Android Gradle projekt (AGP 8.9.1, Gradle 8.11.1, JDK 17).
- České tmavé rozhraní: Rozhovor, Zvuk, Historie, Nastavení a Diagnostika.
- Push-to-talk přes Android on-device SpeechRecognizer, pokud jej zařízení nabízí.
- Kontrola dostupnosti offline českého TTS.
- Výběr souboru GGUF přes Android Storage Access Framework.
- Bez INTERNET permission, účtů, cloudových API a telemetrie.
- GitHub Actions workflow pro sestavení debug APK a spuštění unit testů.

## Důležité limity

Toto zatím není hotový AI asistent. Lokální LLM inference runtime není integrován; výběr GGUF souboru pouze uloží jeho URI a model nespustí. Historie není trvale ukládána. Podpora češtiny v systémovém on-device ASR/TTS závisí na ROM a nainstalovaných hlasových datech. Mužský český hlas není garantován. Audio trasa SOLIX Nexus ANC a jeho multifunkční tlačítko nebyly ověřeny na fyzickém zařízení.

## Sestavení

CI používá JDK 17 a Gradle 8.11.1:

```bash
gradle --no-daemon assembleDebug
gradle --no-daemon test
```

Debug APK se po úspěšném GitHub Actions běhu uloží jako artifact. APK zatím není podepsané produkčním klíčem.

## Další vývoj

1. Ověřit čisté sestavení a testy v GitHub Actions.
2. Doplnit a otestovat lokální GGUF inference runtime vhodný pro ARM64 a omezenou RAM.
3. Přidat bezpečné trvalé ukládání historie.
4. Ověřit české offline ASR/TTS a audio routing na Redmi 13C 5G.
5. Otestovat SOLIX headset button; ponechat push-to-talk jako fallback.


## Aktuální implementační stav

- Historie rozpoznaných přepisů se ukládá lokálně a lze ji smazat z obrazovky Historie.
- Import GGUF zatím pouze ukládá URI. Není připojen runtime llama.cpp ani jiný engine; chatové odpovědi proto nejsou generovány.
- Offline ASR/TTS a kompatibilita Bluetooth se musí ověřit na konkrétním telefonu a sluchátkách.
- Debug APK se publikuje jako GitHub Actions artefakt pouze po úspěšném sestavení a testech.
