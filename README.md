# Kataklizm
Realistyczne klęski żywiołowe dla Minecraft 1.21.1 (NeoForge). Mod musi być na serwerze i u graczy.

## Komendy (wymagane uprawnienia operatora)
`/kataklizm start <tornado|huragan|pozar|zamiec|tsunami> [1-5]` (tornado: 0-5)
`/kataklizm stop`

## Zjawiska
| Zjawisko | Model |
|---|---|
| Tornado | skala EF0-EF5 (33-98 m/s, od cienkiej liny po klin), trójwymiarowy lej, wir Rankine’a, prąd wstępujący, odłamki, zdzieranie darni od EF4 |
| Huragan | kategorie 1-5, profil Hollanda, spokojne oko, silniejsza prawa strona, fala sztormowa, słabnięcie nad lądem |
| Pożar | paliwo, wiatr, nachylenie, deszcz, przerzuty żaru, pogorzelisko |
| Zamieć | porywy, zaspy po zawietrznej, zamarzająca woda, wychłodzenie (skórzana zbroja i ogień chronią) |
| Tsunami | wstrząs, cofnięcie morza, 3 fale, spiętrzenie na płyciźnie, wysokie wały zatrzymują wodę |

Skala gry jest zmniejszona: huragan ma dziesiątki-setki bloków, nie setki kilometrów, i trwa minuty, nie dni.

## Rady
- Osłona przed wiatrem i kucanie zmniejszają spychanie. W trybie kreatywnym wiatr nie działa na gracza.
- **Barometr** pokazuje ciśnienie i wiatr. **Syrena** ostrzega w promieniu 350 bloków.
- Konfiguracja: `config/kataklizm-common.toml` (naturalne występowanie, szansa, niszczenie bloków, limity).
- Skrzynie, piece i inne bloki z zawartością nie są niszczone przez wiatr ani falę.

## Budowanie
`./gradlew build` (Java 21). Gotowy plik w `build/libs/`. Każdy push na `main` buduje mod i publikuje GitHub Release.
