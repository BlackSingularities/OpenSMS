# Zmiany

## 1.7.0

### Nowe

- **Pełna kopia zapasowa**: jeden plik z SMS-ami, MMS-ami i ich załącznikami, ustawieniami, szablonami, blokadami, przypięciami i archiwum. Można ją zaszyfrować hasłem (AES-256). Starsze kopie JSON nadal da się przywrócić.
- **Jasny motyw**: ciemny, jasny albo jak w telefonie (Ustawienia → Wygląd).
- **Nagrywanie głosu**: mikrofon przy pustym polu pisania. Odebrane nagrania odtwarzają się w rozmowie, z paskiem postępu.
- **Filmy w MMS** są zmniejszane do limitu; gdy film jest za długi, aplikacja podaje, ile sekund się zmieści.
- **Planowanie MMS**: zaplanujesz też wiadomość ze zdjęciem, filmem lub nagraniem.
- **Dźwięk wybranej rozmowy**: menu rozmowy → „Dźwięk tej rozmowy”.
- **Raporty doręczenia MMS**, o ile obsługuje je operator. W grupie „Dostarczono” pojawia się, gdy potwierdzą wszyscy.
- **Ponawianie MMS** przy braku sieci: po 1, 5, 20 i 60 minutach.
- **MMS w roamingu** domyślnie nie pobiera się sam, tylko czeka na „Pobierz”. Zmienisz to w ustawieniach wysyłania.

### Poprawione

- **Nowe wiadomości nie oznaczają się same jako przeczytane**, gdy aplikacja jest w tle albo zablokowana, a rozmowa została otwarta. To samo kasowało powiadomienie krótko po pokazaniu i mogło uciąć jego dźwięk.
- **Bezpieczny kosz**: nowa wiadomość od razu wyciąga rozmowę z kosza, a czyszczenie po 30 dniach pomija rozmowy z nowszymi wiadomościami. Po przeniesieniu danych na inny telefon kosz, archiwum i przypięcia nie wskazują cudzych rozmów.
- **Zaplanowane wiadomości nie giną**: przy błędzie zostają na liście albo w rozmowie i przychodzi powiadomienie; „Wysłano” pojawia się dopiero po potwierdzeniu wysłania.
- **Ostrożniejszy filtr spamu**: zwykły link od kuriera, sklepu czy przychodni już nie wystarcza do zatrzymania. O zatrzymanej wiadomości informuje ciche powiadomienie, a „To nie spam” przywraca ją i zapamiętuje nadawcę. Podejrzane wiadomości zostają na liście także przy wyłączonym zapisywaniu.
- **MMS**: błąd operatora przy pobieraniu nie zapisuje już pustej wiadomości – pobranie można ponowić.
- **Menu numeru, e-maila i linku** w treści: kopiuj, zadzwoń, napisz SMS, dodaj do kontaktów, otwórz – zamiast natychmiastowego dzwonienia.
- Cyferki na zakładkach (także Archiwum i Kosz) pokazują tylko rozmowy z nieprzeczytanymi.
- Numer zapisany bez +48 otwiera istniejącą rozmowę zamiast pustej.
- **Wyszukiwanie prowadzi do wybranej wiadomości**, także bardzo starej, i nie rozróżnia „ŻABA” od „żaba”.
- **Kod jednorazowy nie wycieka** na przycisk powiadomienia, gdy podgląd treści jest wyłączony. Na ekranie blokady widać wtedy „Nowa wiadomość” zamiast niczego.
- **Nieudana odpowiedź z powiadomienia** zawsze daje znać i nie przepada.
- **Osobne SMS-y do kilku osób** nie otwierają już pustej rozmowy, a błąd nie grozi duplikatami.
- Wyjście z rozmowy w trakcie wysyłania nie wrzuca z powrotem do niej.
- Grupowy MMS nie dodaje Twojego numeru do uczestników; w razie potrzeby wpisz go w „Mój numer”.
- Grupa z numerami spoza kontaktów pokazuje w tytule pełne numery zamiast „+48, +48”.
- Podpis nie dokleja się do reakcji, więc odbiorca widzi emoji.
- Usunięta wiadomość nie wraca po szybkim zamknięciu aplikacji.
- „Oznacz jako nieprzeczytane” działa także wtedy, gdy ostatnia wiadomość jest Twoja.
- Błąd okna biometrii nie otwiera już zablokowanej aplikacji – zamiast tego pojawia się PIN telefonu.

## 1.6.2

- **Ikona kopiowania tuż za kodem**: mała ikona stoi w tekście zaraz za kodem, przy górnej krawędzi wiersza, i nie zasłania treści – dalszy tekst zaczyna się za nią.
- Przy kilku kodach w wiadomości każdy ma własną ikonę; zastąpiły one przyciski pod treścią.

## 1.6.1

- **Kilka kodów w jednej wiadomości**: każdy kod jest wyróżniony w treści i ma pod nią własny przycisk z ikoną kopiowania. Rozpoznawane są m.in. „Kod 1: … kod 2: …”, „PIN … PUK …” i listy kodów.
- Powiadomienie pokazuje przyciski kopiowania dla dwóch pierwszych kodów i nie znika po skopiowaniu jednego z nich. Pozostałe kody są w oknie „Kopiuj…”.

## 1.6.0

- **Kopiowanie prosto z powiadomienia**: nowy przycisk „Kopiuj…” otwiera okno z pełną treścią wiadomości (także tą, której powiadomienie nie mieści). Można zaznaczyć palcem dowolny fragment albo jednym dotknięciem skopiować kod, numer, link, e-mail, numer nadawcy lub całość.
- **Kopiowanie fragmentu w rozmowie**: przytrzymaj wiadomość i wybierz „Kopiuj fragment…”.
- **Mniej ucięte powiadomienia**: kod z dalszej części SMS-a widać od razu na początku, znikają puste linie i techniczne dopiski, a przycisk kopiowania kodu jest pierwszy. Komunikaty o błędach wysyłania i pobierania MMS rozwijają się w całości.
- Większy znaczek kopiowania kodu na dymku – łatwiej w niego trafić.

## 1.5.5

- Obok „Postaw kawę” jest teraz także link PayPal do wsparcia rozwoju.

## 1.5.4

- Aktualizacja z poziomu aplikacji zawsze pyta o potwierdzenie w systemowym oknie instalacji, zamiast instalować się po cichu. Cicha instalacja w aplikacji z dostępem do SMS-ów mogła sprawiać, że Google Play Protect oznaczał OpenSMS jako niebezpieczny.

## 1.5.3

- **Lepsze wykrywanie kodów**: znaczek kopiowania pojawia się przy SMS-ach z kodem przypiętym do domeny (ostatnia linia „@www.paypal.com #392843”, standard WebOTP) – wyróżniony jest kod w treści, nie w technicznym dopisku.
- Kod stojący tuż po słowie „kod”, „code”, „PIN” czy „hasło” („PayPal: kod 392843”, „użyj kodu 5521”) jest rozpoznawany bez dwukropka.
- Kody Google w formacie „G-482913” też są wykrywane.

## 1.5.2

- **Numery i linki znowu widoczne**: w skinie „Bez dymków” numer telefonu, link czy e-mail w odebranej wiadomości był malowany czernią na czarnym tle i znikał z treści. Linki mają teraz zawsze kolor tekstu dymka (z podkreśleniem), więc są czytelne w każdym skinie.
- „Jasne tło” dymka (od którego zależą wyróżnienia i znaczek kodu) liczy się z faktycznego koloru tła, a nie z koloru tekstu.
- Załączniki (plik, nagranie, wizytówka) i MMS czekający na pobranie biorą kolory ze skina – nie znikają już np. w „Bez dymków” ani na białym dymku „Komiksu”.
- Nowy test sprawdza kontrast tekstu we wszystkich skinach.

## 1.5.1

- **Jedna godzina pod serią SMS-ów**: kilka wiadomości od tej samej osoby w ciągu 10 minut ma godzinę tylko pod ostatnią (wcześniej seria kończyła się po 2 minutach przerwy). Godzinę dowolnego dymka pokazuje jego dotknięcie.
- Awatar w rozmowie grupowej nie wisi już nad dymkiem, gdy pod nim nie ma godziny.

## 1.5.0

- **Style dymków**: 14 gotowych skinów do wyboru z miniaturą – Klasyczny, iOS, iOS SMS, Material, Ocean, Zachód, Zorza (gradienty), Neon, Szkło, Papier, Terminal (krój o stałej szerokości), Komiks i Bez dymków.
- **Ogonek jak w iOS**: część skinów ma ogonek przy ostatnim dymku serii; krawędzie dymków w serii zostają w jednej linii.
- **Własny skin**: kolor moich i odebranych wiadomości z palety albo dokładnie (odcień, nasycenie, jasność), drugi kolor dla gradientu, ogonek i obwódka. „Edytuj ręcznie” zaczyna od kolorów obecnego skina; kolor tekstu dobiera się sam, żeby był czytelny.
- Wybór skina ustawia pasujące zaokrąglenie, które dalej można zmienić suwakiem.
- **Odstępy działają mocniej**: „Ciasno” skleja dymki niemal na styk, „Luźno” jest wyraźnie luźniej, doszła opcja „Bardzo luźno”.
- W ustawieniach pod opcjami z przełącznikiem nie powtarza się już wybrana wartość – widać ją w przełączniku obok.

## 1.4.9

- **Odpowiedź wyciąga rozmowę z archiwum**: wysłanie wiadomości w zarchiwizowanej rozmowie (z aplikacji, z powiadomienia lub szybką odpowiedzią) przywraca ją do listy głównej.

## 1.4.7

- **Kod, znaczek i podświetlenie zawsze w zgodzie**: detektor zwraca teraz miejsce kodu w treści, więc wyróżnienie w dymku nie rozjeżdża się z tym, co kopiuje znaczek. Działa też dla kodów pisanych ze spacją lub myślnikiem w dowolnym układzie, nie tylko „123 456”.
- Menu po przytrzymaniu wiadomości pokazuje „Kopiuj kod” tylko przy wiadomościach przychodzących – tak samo jak znaczek w dymku.
- Akcja „Kopiuj kod” w powiadomieniu również dotyczy wyłącznie wiadomości przychodzącej.
- Kod bywa wykrywany w dłuższych wiadomościach: limit podniesiony z 400 do 1200 znaków, więc sklejony SMS wieloczęściowy i tekst MMS-a nie przepadają.
- Zamiana emotikon na emoji nie przesuwa już podświetlenia kodu.

## 1.4.6

- **Znaczek kopiowania kodu pojawia się tylko przy prawdziwym kodzie**: wiadomości reklamowe banków, w których słowa „BLIK”, „transakcja” czy „potwierdź” występują na co dzień, nie zapalają już kółka z kodem.
- Sam ciąg cyfr nie wystarczy – potrzebna jest zapowiedź kodu w pobliżu: albo jednoznaczna („kod weryfikacyjny”, „OTP”, „3D Secure”), albo słabsze słowo wraz z wyraźnym przypisaniem („kod: 123456”, „kod to 123456”).
- Numery telefonu (infolinia, numer z przedrostkiem +48) i adresy stron nie są już brane za kod.
- Kwoty, procenty, RRSO, raty, numery rachunków i umów oraz daty zapisane jednym ciągiem („12122026”) są pomijane.
- Kod musi stać blisko swojej zapowiedzi, a odległość liczona jest od najbliższego jej wystąpienia, nie od pierwszego słowa w wiadomości.

## 1.4.5

- Ikona aplikacji bez tła: na ekranie głównym widać sam kolorowy emblemat, spójnie z trybem „Bez tła” w OpenDesktop.

## 1.4.4

- **Mniejszy znaczek kopiowania kodu**: jest o połowę mniejszy i siedzi w prawym górnym rogu dymka, więc nie zasłania treści wiadomości.
- W trybie zaznaczania znaczek zostaje w tym samym miejscu i ma ten sam rozmiar.

## 1.4.3

- **Powiadomienia z awatarem nadawcy**: zamiast ikony aplikacji widać zdjęcie kontaktu albo – gdy go nie ma – inicjały na kolorowym tle, dokładnie jak w aplikacji (z uwzględnieniem przełącznika „Kolorowe awatary”). Rozmowy grupowe mają awatar z połówek dwóch uczestników, a każdy nadawca w grupie własne kółko.
- Ten sam awatar ma skrót rozmowy w sekcji „Rozmowy” Androida i w arkuszu udostępniania.
- Powiadomienia o nieudanej wysyłce, MMS do pobrania i zaplanowanych wiadomościach też pokazują awatar odbiorcy.
- Nadawca w powiadomieniu jest powiązany z kontaktem, więc tryb „Nie przeszkadzać” przepuszcza wiadomości od osób oznaczonych jako ważne.
- Porządniejsza treść: godzina ostatniej wiadomości, opis załącznika („Film”, „Nagranie”) w języku telefonu zamiast zawsze po polsku, podgląd w zwiniętym powiadomieniu także dla samych załączników.
- Własne ikony akcji „Odpowiedz”, „Przeczytane” i „Kopiuj kod” (widoczne m.in. na zegarkach i w samochodzie).

## 1.4.2

- Zgłaszanie błędów i sugestii: nowa pozycja „Zgłoś błąd lub sugestię” – opis trafia prosto do autora przez redzikowski.com, e-mail jest opcjonalny.
- Po nieoczekiwanym zamknięciu aplikacja przy następnym uruchomieniu proponuje wysłanie raportu o błędzie – tylko za zgodą użytkownika.
- „Dodaj do kontaktów” w menu rozmowy znów działa także z aplikacjami kontaktów, które nie obsługują „dodaj lub edytuj” (np. OpenDial); gdy żadna aplikacja nie odpowie, pojawia się komunikat.
- Nazwy nadawców odświeżają się od razu po dodaniu albo zmianie kontaktu (także na karcie SIM) – bez restartu aplikacji.
- Poprawka budowania: wersje 1.4.0 i 1.4.1 nie powstały przez zasób o nazwie zastrzeżonej w Javie.

## 1.4.1

- **Wybór języka**: Ustawienia → System → Język – „Automatycznie” (jak telefon) albo dowolny dostępny język; ten sam wybór jest w systemowych ustawieniach języka aplikacji (Android 13+).
- **Łatwe dodawanie języków**: nowy plik `values-xx/strings.xml` wystarczy – lista języków w aplikacji i w systemie tworzy się sama. Instrukcja w `TRANSLATING.md`, a test pilnuje zgodności tłumaczeń.

## 1.4.0

- **Język angielski**: wszystkie napisy przeniesione do zasobów; aplikacja mówi po polsku albo po angielsku zgodnie z językiem telefonu (można go też wybrać osobno dla OpenSMS w ustawieniach systemu). Daty i dni tygodnia także w języku telefonu.
- **Filtr spamu**: podejrzane wiadomości od nieznanych nadawców (fałszywe dopłaty do paczek, „blokada konta”, skrócone linki) trafiają do zatrzymanych zamiast do skrzynki. Działa wyłącznie w telefonie; przełącznik w Ustawieniach → Prywatność i filtry.
- **Reakcje**: „Reacted 👍 to …”, „Liked …”, „Polubiono …” z Google Messages i iPhone'ów pokazują się jako emoji pod wiadomością, a nie jako osobne dymki. Przytrzymaj wiadomość, żeby samemu zareagować.
- **Zaznaczanie wielu wiadomości**: „Zaznacz” w menu wiadomości, potem kopiowanie, przekazanie dalej albo usunięcie kilku naraz.
- **Blokada aplikacji** odciskiem palca, twarzą albo PIN-em ekranu blokady; podgląd w ostatnich aplikacjach jest wtedy zasłonięty.
- **Treść na ekranie blokady** – nowy przełącznik; domyślnie ekran blokady pokazuje tylko „Nowa wiadomość”.
- **Skróty rozmów**: powiadomienia trafiają do sekcji „Rozmowy” Androida (można oznaczyć rozmowę jako priorytetową), a rozmowy pojawiają się w arkuszu udostępniania.
- **Czytnik ekranu**: dymki podają nadawcę i godzinę, akcje przesunięcia na liście są dostępne w menu „Działania” TalkBacka, opisane przyciski i stany.
- Nowe testy: reakcje, filtr spamu, kompletność tłumaczeń i odmiana liczebników.

## 1.3.2

- Bez żadnych wzmianek o GitHubie w aplikacji: nowy adres serwera aktualizacji, komunikaty błędów bez nazw zewnętrznych serwerów.

## 1.3.1

- Komunikat o nowej wersji bez listy zmian, linków i informacji, skąd pobierana jest aktualizacja.

## 1.3.0

- **Emotikony jako emoji**: `:)`, `;)`, `:D`, `XD`, `<3` i kilkadziesiąt innych wzorów pokazuje się w rozmowie i na liście jako emoji – także w środku zdania i zaraz po wyrazie („ok;)”). Sama emotikona w wiadomości rośnie jak duże emoji. Adresy `http://` i zwykłe wyrazy zostają nietknięte, a w bazie zapisana jest oryginalna treść. Przełącznik w Ustawieniach → Wygląd rozmowy.
- **Zaokrąglenie dymków suwakiem** (0–28 dp) zamiast trzech gotowych kształtów, z podglądem na żywo i przyciskiem powrotu do domyślnych 22 dp.
- Nagłówek daty nad wiadomościami bez tła i obwódki – sam napis.
- Zniknął pusty pas między paskiem stanu a treścią: wszystkie widoki zaczynają się od razu pod paskiem.

## 1.2.1

- Baner aktualizacji w aplikacji pokazuje tylko numer nowej wersji, bez listy zmian z GitHuba.

## 1.2.0

- **Przełączanie kart gestem**: przesunięcie palcem w bok po pustym miejscu listy (pod rozmowami albo na pustej liście) zmienia kartę – Wszystkie, Nieprzeczytane, Archiwum itd.
- **Nowa wyszukiwarka**: wyrasta z lupy i płynnie rozciąga się w lewo, zakrywając karty; lista rozmów znika dopiero po wpisaniu tekstu.
- **Powiększanie dwoma palcami także na liście rozmów**, zapamiętywane osobno od rozmowy.
- **Kody jednorazowe**: zamiast przycisku pod dymkiem – mały, dyskretny znaczek kopiowania w prawym górnym rogu kodu; podgląd w ustawieniach wygląda tak samo.
- Komunikat „Nie można odpowiedzieć” na całą szerokość, z tłem zanikającym ku górze i wyśrodkowanym nagłówkiem.
- Liczniki na zakładkach nie są już przycinane przez krawędź przycisku.
- **Planowanie z potwierdzeniem**: w arkuszu „Zaplanuj wysłanie” przełącznik „Zapytaj przed wysłaniem” – o wybranej godzinie przychodzi powiadomienie z przyciskami „Wyślij” i „Nie wysyłaj”; bez niego wiadomość wychodzi sama.
- Uporządkowany wygląd ustawień: równe wysokości i odstępy wierszy, wyrównane nagłówki sekcji, czytelniejsze opisy.

## 1.1.0

- **Powiększanie dwoma palcami** w rozmowie: dymki, tekst, odstępy i zdjęcia płynnie rosną i maleją; plakietka pokazuje procent, dotknięcie wraca do 100%.
- **Wygląd rozmowy** w ustawieniach z podglądem na żywo: kolor własnych wiadomości (biały, srebrny, grafit, kontur), kształt i szerokość dymków, odstępy, kiedy pokazywać godzinę, duże emoji, nagłówki dni i awatary w rozmowach grupowych.
- **Kody jednorazowe**: kod w treści jest wyróżniony i kopiuje się po dotknięciu; pod wiadomością dyskretny przycisk z kodem, który po skopiowaniu na chwilę pokazuje „Skopiowano”.
- Po wysłaniu pole pisania od razu się czyści i tekst nie zostaje już jako szkic; przy błędzie wysyłki treść wraca do pola.
- Przełączniki w ustawieniach nie wychodzą poza ekran, podpowiedź w polu pisania ma ten sam rozmiar co wpisywany tekst, dymki dopasowują szerokość do ekranu.

## 1.0.3

- Liczniki na zakładkach w kolorze akcentu, przypięte do rogu ikony – nie poszerzają już przycisków.
- Wspólna plakietka licznika dla zakładek i przycisku menu, stała wysokość zakładek i płynna zmiana koloru.
- „Szkic:” na liście rozmów w kolorze akcentu (czerwień zostaje dla błędów i usuwania).

## 1.0.2

- Dopasowane kolorystycznie tła ikon aplikacji i spójne zasoby graficzne.
- Nowa ikona aplikacji, warianty systemowe i odświeżona grafika na stronie projektu.

## 1.0.0

- Nowa strona aplikacji z opisem funkcji.
- Jednolita informacja o autorze (Adam Rędzikowski · redzikowski.com) i przycisk „Postaw kawę”.
- Usunięte odnośniki do repozytorium z interfejsu.

Pierwsza stabilna wersja OpenSMS.

- **Kosz**: usunięte rozmowy czekają 30 dni na przywrócenie; można je też usunąć na zawsze albo opróżnić kosz.
- **Cofnij**: po archiwizacji, przypięciu, oznaczeniu, wyciszeniu, blokadzie i usunięciu komunikat ma przycisk „Cofnij”.
- **Filtry jako ikony**: kategorie u góry pokazują same ikony, nazwę ma tylko otwarta.
- Wydania powstają z tagów `vX.Y.Z`.

## 0.1.0

Pierwsze wydanie OpenSMS – pełna aplikacja do SMS i MMS w stylu OpenPDF.

- **SMS i MMS**: odbieranie, wysyłanie, wiadomości wieloczęściowe, raporty doręczenia, ponawianie nieudanych.
- **MMS**: zdjęcia, filmy, nagrania, pliki i wizytówki; zdjęcia zmniejszane do limitu operatora (300 KB / 600 KB / 1 MB); automatyczne lub ręczne pobieranie; rozmowy grupowe.
- **Rozmowy**: przypinanie, archiwum, wyciszanie, oznaczanie jako (nie)przeczytane, gesty przesunięcia, zaznaczanie wielu, szkice.
- **Wyszukiwanie** w treści SMS i MMS oraz w kontaktach, z podświetleniem wyników.
- **Powiadomienia**: styl rozmowy, odpowiedź bez otwierania aplikacji, „Przeczytane”, kopiowanie kodów jednorazowych jednym dotknięciem.
- **Wiadomości zaplanowane**, szablony szybkich odpowiedzi, podpis, tryb bez polskich znaków (160 znaków w SMS).
- **Dual SIM**: wybór karty przy wysyłce i domyślna karta.
- **Filtr spamu**: blokowanie numerów, słów kluczowych i nieznanych nadawców; lista zatrzymanych wiadomości z przywracaniem.
- **Kopia zapasowa** SMS do pliku JSON i import bez duplikatów; statystyki.
- **Automatyczne aktualizacje** z GitHub Releases – pobieranie i instalacja jednym dotknięciem.
