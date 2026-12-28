<!-- header:start -->
<h1 align="center">OpenSMS</h1>

<p align="center">
  <a href="https://redzikowski.com/portfolio/opensms"><img src="docs/readme/icon.png" alt="OpenSMS" width="128" height="128"></a>
</p>

<p align="center">
  <strong>Wiadomości, które zostają w telefonie. SMS, MMS i rozmowy grupowe bez reklam, śledzenia i cudzych serwerów.</strong><br>
  <em>Messages that stay on your phone. SMS, MMS and group chats without ads, tracking or third-party servers.</em>
</p>

<p align="center">
  <a href="https://redzikowski.com/portfolio/opensms"><img alt="download" src="https://img.shields.io/github/v/release/BlackSingularities/OpenSMS?label=download&color=fe7d37&filter=v*"></a>
  <a href="https://buycoffee.to/adamredzikowski"><img alt="support buycoffee.to" src="https://img.shields.io/badge/support-buycoffee.to-ff5f5f"></a>
  <a href="https://paypal.me/AdamRedzikowski"><img alt="support PayPal" src="https://img.shields.io/badge/support-PayPal-0070ba"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-34A853">
</p>

<p align="center">
  <img src="docs/readme/screenshot-1.webp" alt="Lista rozmów z nieprzeczytanymi wiadomościami" width="260">
  <img src="docs/readme/screenshot-2.webp" alt="Rozmowa SMS z polem odpowiedzi" width="260">
  <img src="docs/readme/screenshot-3.webp" alt="OpenSMS – Rozmowy (Android)" width="260">
</p>
<!-- header:end -->

**Otwarta aplikacja do SMS i MMS na Androida** – czarno-biały, szybki interfejs w stylu OpenPDF, bez reklam i śledzenia. Wiadomości zostają w telefonie; aplikacja łączy się z internetem wyłącznie po aktualizacje.

[![Build & Release](../../actions/workflows/android.yml/badge.svg)](../../actions/workflows/android.yml)

## Pobieranie

Najnowszy plik jest zawsze w **[Releases → Latest](../../releases/latest)**. Każdy wypchnięty tag `vX.Y.Z` buduje i publikuje nową wersję automatycznie, a aplikacja sama proponuje aktualizację.

1. Pobierz `OpenSMS-x.y.z.apk` na telefon.
2. Otwórz plik i zezwól na instalację z tego źródła.
3. Przy pierwszym uruchomieniu ustaw OpenSMS jako **domyślną aplikację SMS** – Android pozwala odbierać i wysyłać SMS tylko jednej aplikacji.
4. Wymagany Android 10 (API 29) lub nowszy.

## Funkcje

### Wiadomości
| Funkcja | Opis |
|---|---|
| **SMS** | Wiadomości wieloczęściowe, licznik znaków i części, raporty doręczenia, ponawianie nieudanych jednym dotknięciem. |
| **MMS** | Zdjęcia, filmy, nagrania, pliki i wizytówki (vCard). Zdjęcia i filmy zmniejszane do limitu operatora, nagrywanie głosu, planowanie, raporty doręczenia i ponawianie. Własny koder/dekoder PDU – wysyłanie i pobieranie bez bibliotek zewnętrznych. |
| **Rozmowy grupowe** | Jako MMS (wszyscy widzą odpowiedzi) albo osobny SMS do każdego. |
| **Linki i kody** | Klikalne adresy, e-maile i numery; przycisk „Kopiuj kod” przy kodach jednorazowych. |
| **Dual SIM** | Wybór karty przy każdej wiadomości i domyślna karta. |

### Porządek
- Przypinanie, archiwum, wyciszanie rozmów, oznaczanie jako przeczytane/nieprzeczytane.
- Gesty przesunięcia w lewo i w prawo (do wyboru: archiwizuj, przeczytane, przypnij, usuń).
- Zaznaczanie wielu rozmów, szkice zapisywane automatycznie.
- Wyszukiwanie w treści SMS i MMS (z podświetleniem), w kontaktach i numerach.

### Wygoda
- Powiadomienia w stylu rozmowy: odpowiedź bez otwierania aplikacji, „Przeczytane”, kopiowanie kodu.
- Wiadomości zaplanowane (przytrzymaj przycisk wysyłania), szablony szybkich odpowiedzi, podpis.
- Tryb „bez polskich znaków” – SMS mieści 160 zamiast 70 znaków.
- Przeglądarka zdjęć z powiększaniem, zapis załączników do galerii, przekazywanie dalej.

### Prywatność
- Blokowanie numerów, słów kluczowych i nieznanych nadawców (oraz numerów zablokowanych w systemie).
- Lista zatrzymanych wiadomości z możliwością przywrócenia.
- Ukrywanie treści w powiadomieniach.

### Kopia i statystyki
- Pełna kopia zapasowa (SMS, MMS, ustawienia, szablony, blokady) z opcjonalnym szyfrowaniem hasłem i przywracanie bez duplikatów.
- Statystyki: liczba wiadomości, najczęstsi rozmówcy, pora dnia.

## Aktualizacje

Aplikacja sprawdza przy starcie najnowsze wydanie na GitHubie. Baner „Nowa wersja” pobiera APK i instaluje go przez systemowy instalator. Od Androida 12, gdy aplikacja sama zainstalowała poprzednią wersję, kolejne aktualizacje przechodzą bez dodatkowego potwierdzenia.

## Budowanie

```bash
gradle :app:assembleDebug
```

Wymagane JDK 17 i Android SDK (compileSdk 36). Wydanie powstaje na GitHub Actions po wypchnięciu tagu `vX.Y.Z` zgodnego z plikiem `VERSION` (np. `git tag v1.0.0 && git push origin v1.0.0`); podpis z sekretów `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`.

### Struktura
| Katalog | Zawartość |
|---|---|
| `data/` | Dostęp do bazy SMS/MMS, kontakty, karty SIM, ustawienia, kopia zapasowa. |
| `sms/` | Wysyłanie SMS, odbiór (`SMS_DELIVER`), statusy, szybka odpowiedź z ekranu połączenia. |
| `mms/` | Koder/dekoder PDU, wysyłanie, pobieranie i zapis MMS. |
| `notify/` | Powiadomienia i ich akcje. |
| `schedule/` | Wiadomości zaplanowane. |
| `update/` | Aktualizacje z GitHub Releases. |
| `ui/` | Interfejs w Jetpack Compose. |

## Licencja

MIT – zobacz [LICENSE](LICENSE).

## Plakaty

<!-- posters:start -->
<p align="center">
  <img src="docs/posters/android.png" alt="OpenSMS – Android" width="460">
</p>

<p align="center"><a href="https://redzikowski.com/portfolio/opensms">redzikowski.com/portfolio/opensms</a></p>
<!-- posters:end -->
