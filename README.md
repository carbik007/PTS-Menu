# PTS Menu 1.0.10

První verze interní Android aplikace pro společný výběr dnešního oběda.

## Funkce

- načítá aktuální nabídky z existující služby PTS,
- zobrazuje restaurace ve stejném pořadí jako web,
- uživatel při prvním spuštění zadá své jméno,
- u každého jídla lze přidat nebo odebrat vlastní hvězdičku,
- u jídla se živě zobrazují jména všech zájemců,
- nahoře zobrazuje akordeon „uživatel – restaurace“ a po rozbalení jednotlivá označená jídla,
- nad uživatelským souhrnem vyhodnocuje shodu restaurací podle počtu různých uživatelů,
- po klepnutí na rozbalené jídlo přejde na příslušnou nabídku,
- cílové jídlo se po přesunu krátce barevně zvýrazní,
- umožňuje načíst nabídku dalšího dne a vrátit se zpět,
- nabízí v horní liště režim velkého písma (150 %) s ikonou vodicího psa a přirozenou nahrávkou dvojitého štěknutí,
- umí kostkou náhodně vylosovat hlavní jídlo bez polévek; dlouhým podržením kostek lze určit zahrnuté restaurace,
- obsahuje společné denní vzkazy; každý uživatel může svůj vzkaz upravit nebo smazat,
- u polévek nezobrazuje hvězdičku,
- zobrazuje aktuální verzi aplikace v horní liště,
- odkaz otevře původní nabídku restaurace,
- identita uživatele je chráněna anonymním Firebase účtem.

## Jednorázové nastavení Firebase

1. Na https://console.firebase.google.com vytvořte projekt, například `PTS Menu`.
2. Přidejte Android aplikaci s přesným názvem balíčku `cz.ptsndt.menu`.
3. Soubor `google-services.json` pro balíček `cz.ptsndt.menu` stáhněte z Firebase Console a vložte lokálně do `app/`. Soubor je v `.gitignore`.
4. V **Authentication → Sign-in method** zapněte **Anonymous**.
5. V **Firestore Database** vytvořte databázi v produkčním režimu a jako oblast zvolte evropskou oblast.
6. V konzoli Firestore otevřete **Rules**, vložte obsah souboru `firestore.rules` a pravidla publikujte.
7. Projekt otevřete v aktuálním Android Studiu, proveďte Gradle Sync a spusťte aplikaci.

## Sestavení APK

V Android Studiu zvolte **Build → Build APK(s)**. Výsledný soubor bude v `app/build/outputs/apk/debug/app-debug.apk`. Případně spusťte `gradlew.bat assembleDebug` ve Windows nebo `./gradlew assembleDebug` v Linuxu/macOS.

## Poznámka

Firebase projekt `pts-menu` je nakonfigurován pro anonymní přihlášení a společné výběry ve Firestore. Jídelníčky se načítají z API webové aplikace; Firebase ukládá pouze hvězdičky uživatelů.

Zvuk štěkání: `Dog_Bark.wav`, autor ivolipa, Freesound, Creative Commons 0.

## Načítání dalšího dne

Aplikace posílá do API požadované datum, například `/api/menus?date=2026-10-16&dayOffset=1`. Webový parser rozdělí týdenní nabídku podle jednotlivých dnů a vrátí v poli `date` právě požadovaný den. Sobota a neděle se při přepínání automaticky přeskakují. Pokud některá restaurace zveřejňuje pouze dnešní nabídku, zobrazí se u ní vysvětlující zpráva.
