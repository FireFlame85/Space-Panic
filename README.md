# SPACE PANIC

SPACE PANIC is a native Android cooperative survival game. Each player uses their own phone and local Wi-Fi connection to keep the ship running through increasingly difficult rounds of reactor, oxygen, shield, engine and communications failures.

## Wymagania

- Android Studio (projekt używa Gradle Kotlin DSL)
- Android SDK Platform 35 i Build Tools
- JDK 17
- Gradle 8.9 do budowania z wiersza poleceń (Android Studio obsługuje synchronizację projektu)
- Android 6.0 (API 23) lub nowszy

## Uruchamianie

1. Otwórz folder projektu w Android Studio i poczekaj na synchronizację Gradle.
2. Zainstaluj wymagany Android SDK, jeśli Studio o to poprosi.
3. Uruchom aplikację na telefonie lub emulatorze.
4. Na jednym telefonie wybierz **Utwórz pokój**. Pozostaw aplikację otwartą i przekaż załodze wyświetlony adres IP.
5. Na pozostałych telefonach wybierz **Dołącz do pokoju**, wpisz adres IP kapitana i połącz się.
6. Gdy załoga pojawi się w pokoju, kapitan uruchamia misję.

Telefony muszą być podłączone do tej samej sieci Wi-Fi. Gra używa hostowanego połączenia TCP na porcie **39124**; sieć musi zezwalać urządzeniom na komunikację między sobą. Dołączanie odbywa się przez adres IP, bez serwera internetowego ani konta.

## Pobranie APK bez Android Studio

Repozytorium zawiera workflow GitHub Actions, który buduje debug APK po każdym pushu, dla pull requestów oraz na żądanie. Po wypchnięciu workflow do GitHuba:

1. Otwórz zakładkę **Actions** w repozytorium.
2. Wybierz przebieg **Build Android APK** i poczekaj, aż zakończy się powodzeniem.
3. Pobierz artefakt **space-panic-debug-apk** z sekcji artefaktów na stronie przebiegu.
4. Rozpakuj pobrane archiwum — znajdziesz w nim `app-debug.apk`.

Artefakt jest dostępny przez 14 dni. To debug APK do bezpośredniej instalacji, nie podpisana wersja do publikacji w Google Play.

Z linii poleceń, po skonfigurowaniu Android SDK i Gradle:

```sh
gradle assembleDebug
```

Plik instalacyjny znajdziesz w `app/build/outputs/apk/debug/app-debug.apk`. Możesz go zainstalować przez Android Studio albo:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Rozgrywka

Stan gry jest autorytatywnie przechowywany u kapitana i rozsyłany do klientów. Każdy gracz otrzymuje własne polecenia i przesyła wybór do hosta. Błędne lub niewykonane na czas działania uszkadzają kadłub; losowe burze, wycieki tlenu i ataki obcych dodatkowo obciążają załogę. Przetrwanie kolejnych fal zwiększa wynik oraz tempo awarii. Ustawienia pozwalają zapisać nazwę gracza i wyciszyć proceduralną muzykę tła oraz sygnały alarmowe.

## Identyfikator aplikacji

- Pakiet: `com.spacepanic.game`
- Minimalny poziom API: 23
- Język interfejsu: polski
