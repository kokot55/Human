# Ochrana soukromí

Aplikace nemá INTERNET permission, analytiku, účet ani cloudové endpointy. Mikrofon se používá až po výslovném stisku a oprávnění. Rozpoznávání požaduje on-device rozpoznávač Androidu; při jeho absenci se aplikace zastaví s diagnostikou. TTS používá pouze dostupné lokální hlasy. Systémové komponenty Androidu jsou mimo kontrolu aplikace; uživatel má ověřit, že zvolený poskytovatel funguje offline. `allowBackup=false`. Historie v původním prototypu není trvale ukládána; URI modelu může být uloženo v lokálních preferencích.

## Neimplementované funkce

Výběr souboru GGUF není inference. Lokální LLM runtime, trvalá historie a potvrzené ovládání SOLIX multifunkčním tlačítkem nejsou v této verzi implementovány.
