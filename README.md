# HUMAN × AI Brain Bridge

Nativní Android aplikace pro českého offline hlasového asistenta.

## Implementace

- Java UI + Kotlin bridge pro lokální inference.
- llama.cpp přes Android AAR `dev.ffmpegkit-maintained:llama-android:0.1.1`.
- GGUF model se vybírá přes Android Storage Access Framework; při první otázce se zkopíruje do soukromého úložiště aplikace. Importní limit je 2 GB a před kopírováním se kontroluje volné místo s rezervou 256 MB.
- Inference běží lokálně na CPU, ARM64, bez GPU/CUDA a bez síťového API.
- Nastavení inference: kontext 1024 tokenů, 2 CPU vlákna, max. 160 generovaných tokenů.
- Český systémový prompt; odpověď se zobrazí a předá Android TTS, pokud je dostupný offline český hlas.
- Historie přepisů a odpovědí se ukládá lokálně.
- Aplikace nemá INTERNET permission.

## Doporučený model pro slabší telefon

Začni s **Qwen2.5-0.5B-Instruct GGUF**, kvantizace Q4 (např. Q4_K_M). Model není součástí APK; uživatel ho musí získat samostatně a vybrat v aplikaci. FP16 soubor o velikosti 1,17 GB se nyní vejde do importního limitu, ale není doporučený pro telefon s omezenou RAM: načtení může selhat nebo Android může proces ukončit. Vzhledem k omezené RAM cílového telefonu nezačínej s 2B/3B modely.

Oficiální repozitář modelu: https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF

## Použití

1. Nainstaluj aplikaci.
2. Získej kompatibilní GGUF soubor pro Qwen2.5-0.5B-Instruct.
3. V aplikaci otevři **Nastavení → Vybrat místní model GGUF**.
4. Vyber soubor `.gguf`.
5. Otevři **Rozhovor** a použij push-to-talk.
6. První inference může trvat déle, protože se model zkopíruje a načte. Další požadavky používají načtený model, dokud aplikace běží.

## Technické limity

- Bezplatný AAR je CPU/NEON a ARM64; nepodporuje Vulkan GPU ani streamování tokenů.
- Výstup se vrací až po dokončení celé odpovědi.
- Kontext je záměrně omezen na 1024 tokenů kvůli RAM.
- Kvalita češtiny závisí na zvoleném modelu.
- Offline ASR/TTS závisí na Android ROM a lokálně nainstalovaných jazykových datech.
- SOLIX Nexus ANC audio routing a multifunkční tlačítko nejsou ověřeny na fyzickém zařízení.
- Aplikace není zatím ověřena na Redmi 13C 5G; je nutný test skutečného APK a GGUF modelu.

## Sestavení

CI používá JDK 17 a Gradle 8.11.1:

```bash
gradle --no-daemon assembleDebug
gradle --no-daemon test
```

Debug APK se publikuje jako GitHub Actions artifact pouze po úspěšném sestavení a testech. APK zatím není podepsané produkčním klíčem.
