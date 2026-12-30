# Tesztjelentés – YTDLP Studio Androidra 0.1.0

Dátum: 2026-11-09 · Környezet: Windows 11, Android Studio JDK 25, Gradle 9.6.1, AGP 9.4.1,
Kotlin 2.4.21 · Emulátor: Android 17 (API 37), x86_64, Google Play-rendszerkép.

## 1. Automatikus tesztek (`gradlew testDebugUnitTest`)

28 teszt, mind sikeres.

| Tesztosztály | Db | Mit ellenőriz |
|---|---|---|
| TimeAndUrlTest | 4 | időpontok beolvasása/formázása, méretformátum (1,5 MB / 1.5 MB), link-ellenőrzés (file:, javascript:, jelszavas, szóközös linkek elutasítása), link kiemelése megosztott szövegből, YouTube/lista felismerése, oldalazonosító a korlátozáshoz, nyelvnevek magyarul/angolul, ISO 639-2 kódok |
| MetadataTest | 5 | valódi yt-dlp JSON (több nyelvű hangsáv, fejezetek, minőségek), feliratfajták (eredeti/automatikus/fordított, forrásnyelv), a kézi felirat HLS-tükre rejtve, „AI-szinkron” csak jelölés esetén, lejátszási lista (elérhetetlen elemek, hiányzó linkek pótlása) |
| ArgumentTest | 8 | vágás + több hangsáv (MKV, `--download-sections`, `--force-keyframes-at-cuts`), alapértelmezett formátumválasztó és kompatibilitási rendezés, WebM, hangmódok (M4A/MP3/eredeti, nyelvenkénti fájlnév, kis forrás hangkivonáshoz), feliratterv (névütközés elkerülése, `zh\-Hans`), bevitel-ellenőrzés, mentett elemzés újrahasznosítása és kíméletes mód, nyitott végű szakasz, méretbecslés |
| ErrorTest | 1 | robotellenőrzés, 429 (az FFmpeg saját sorával is), korhatár, 403 besorolása; ismeretlen hiba összefoglalója; elavult forrás felismerése |
| SubtitleTrimTest | 3 | SRT vágás és eltolás, VTT fejléc/STYLE megtartása, belső időbélyegek, üres eredmény, BOM és CR-CR-LF sorvégek |
| ProgressTest | 2 | több sáv haladása előre ismert méretekkel, FFmpeg-szakasz haladása és hátralévő idő |
| VersionsTest | 1 | yt-dlp verzió-összehasonlítás (Nightly is), életkor, SHA2-256SUMS és GitHub-kivonat értelmezése |
| FinalizeTest | 2 | videó + feliratok együttes, ütközésmentes elnevezése („(3)”), nyelvkód a fájlnévből, mappanév, MIME-típusok |
| StringsTest | 2 | a magyar és angol szövegek kulcsai és helyőrzői egyeznek; minden hivatkozott szöveg létezik, nincs használaton kívüli |

A kiadási build lint-ellenőrzése (`lintVitalRelease`) hiba nélkül lefut.

## 2. Kézi tesztek emulátoron

| # | Teszt | Eredmény |
|---|---|---|
| 1 | Telepítés, első indítás: a Python, FFmpeg és QuickJS kicsomagolása | ✅ kb. 2 s alatt „Engine ready” |
| 2 | A beépített yt-dlp (2025.11.12) elavultságának jelzése | ✅ „yt-dlp is 362 days old” sáv frissítés gombbal |
| 3 | yt-dlp-frissítés a sávból | ✅ 2026.10.26 telepítve; SHA-256 `e51e69e8…db05afbf3` egyezik a GitHub hivatalos kivonatával; próbafuttatás után csere |
| 4 | Frissítés, amikor a GitHub a SHA2-256SUMS fájlra 504-et ad (valós GitHub-zavar) | ✅ a GitHub API kivonatával ellenőrzött; ellenőrzés nélkül nem telepít |
| 5 | Megosztás fogadása (szöveg + link) | ✅ a link kiemelve, elemzés automatikusan indul |
| 6 | YouTube-elemzés a teszthálózaton | ⚠️ a YouTube robotellenőrzést kért (a hálózat ideiglenes korlátozása); a hiba érthetően jelenik meg, lenyitható részletekkel, „yt-dlp frissítése” és „Újra” gombbal; a YouTube-letöltések 15 percre szünetelnek |
| 7 | Elemzés: Wikimedia Commons-videó (Big Buck Bunny, CC BY) | ✅ cím, hossz, 6 minőség, 31 felirat, méretbecslés |
| 8 | Videó 240p, MP4, 15 s-os részlet, magyar felirat beágyazva | ✅ szakaszletöltés FFmpeg-gel, MP4-be csomagolás, felirat letöltése és SRT-re alakítása; a kész fájl a Download/YTDLP Studio mappában |
| 9 | A 8. pont fájljának ellenőrzése a számítógépen (ffprobe) | ✅ VP9 + Opus + `mov_text` feliratsáv `hun` nyelvi címkével; a feliratok a részlet elejéhez igazítva (20,3 s → 0,3 s) |
| 10 | Olyan részlet, amelyben nincs felirat (1:00–1:15) | ✅ a javítás után: üres feliratfájl nem kerül mentésre, érthető figyelmeztetés |
| 11 | Csak hang, MP3, részlet | ✅ ExtractAudio; a hangot a ≤480p-s forrásból veszi, nem a 4K-sból |
| 12 | Kész fájl megnyitása (▶) | ✅ a Google Fotók megnyitja |
| 13 | Megszakítás 4K-s letöltés közben | ✅ (javítás után) „Megszakítva” állapot, nem marad Python/FFmpeg folyamat, a munkamappa kiürül |
| 14 | Nyelvváltás a Beállításokban (Magyar ↔ English) | ✅ azonnal, újraindítás nélkül; az elemzés megmarad |
| 15 | Sötét téma | ✅ |
| 16 | Kiadási (R8-cal optimalizált, aláírt) APK | ✅ (javítás után) motor, frissítés, elemzés, MP3-letöltés működik; `apksigner verify` sikeres |
| 17 | Fájlnév-ütközés a Download mappában | ✅ „(1)” utótaggal ment |

## 3. A tesztelés során talált és javított hibák

1. A kiadási build R8-optimalizálása átnevezte az Apache Commons Compress reflexióval használt
   osztályait, ezért a motor nem indult → megőrzési szabályok.
2. Megszakításkor a feladat „Sikertelen” lett „Megszakítva” helyett (az olvasó szál kivételt kapott) → javítva.
3. A YouTube korlátozása minden oldal letöltését megállította → a szünet csak a korlátozó oldalra vonatkozik.
4. Az FFmpeg saját HTTP-hibái (pl. 429) nem kerültek a hibaelemzésbe, ezért félrevezető
   „ffprobe” üzenet jelent meg → bekerülnek.
5. Üres (a részletben szöveget nem tartalmazó) feliratfájl mentése és a beágyazás hibája → kiszűrve, figyelmeztetéssel.
6. Hangkivonásnál külön hangsáv nélküli oldalon a 4K-s forrás töltődött le → `-S res:480`.
7. Letöltés indításakor nyitva maradt a billentyűzet → bezáródik.
8. A WebVTT STYLE blokkja vágáskor elveszett (a számítógépes változatban is így van) → javítva.
9. A frissítési hiba a „régi yt-dlp” sávon nem látszott → megjelenik.
10. A sorkártyák rövid leírása nyelvváltás után a régi nyelven maradt → megjelenítéskor készül.

## 4. Nem tesztelt / korlátok

- **YouTube-letöltés élesben**: a teszthálózatot a YouTube a teszt idején korlátozta (lásd 6.),
  ezért YouTube-videót nem sikerült letölteni. A YouTube-specifikus logika (hangsávok, feliratfajták,
  formátumválasztók) valódi yt-dlp JSON-on, egységtesztekkel ellenőrzött, és ugyanaz, mint a
  számítógépes változatban.
- Lejátszási lista élesben (csak egységteszt), egyéni mentési mappa (SAF), „csak Wi-Fi-n” mód,
  értesítések megjelenése, valódi telefon (csak x86_64 emulátor), Android 10–12.

## 5. Google Drive-fájlok (0.2.0, 2026-12-30)

Környezet: Android 17 (API 37) emulátor, x86_64, ablak nélkül; yt-dlp 2026.10.26; debug build. Az egységtesztek
száma 39 (az új DriveTest 11 teszttel: linkfajták, letöltési címek, megbízható kiszolgálók, fájlnevek, mappalista,
nagy fájl figyelmeztető oldala, letöltési korlát oldala), mind sikeres.

| # | Teszt | Eredmény |
|---|---|---|
| 1 | Kiindulás: a kiadott 0.1.0 egy Drive-on lévő szövegfájllal | ❌ „HTTP Error 400” – a yt-dlp a Drive-ról csak videót és hangot kezel; a Drive-videó működött |
| 2 | Szövegfájl és PPTX letöltése | ✅ a tartalom megegyezik a számítógépen letöltöttel (SHA-256), a rendszer a helyes fájltípust kapja |
| 3 | Google-dokumentum DOCX-ben és PDF-ben; Google-táblázat XLSX-ben; Google-diasor PPTX-ben | ✅ ép fájlok, az eredeti címmel |
| 4 | Mappa (16 elem): lista, letöltés almappába, almappák megnyitása, Vissza gomb | ✅ 7 fájl a `gdown` almappában |
| 5 | `open?id=` link | ✅ a valódi célja (dokumentum) nyílik meg |
| 6 | Nem létező vagy nem elérhető fájl | ✅ „A Drive-fájl nem érhető el” magyarázattal |
| 7 | 499 MB-os fájl: haladás, repülőgép mód közben, majd vissza | ✅ onnan folytatja, ahol megszakadt; megszakításkor nem marad félkész fájl |
| 8 | 86,6 MB-os videó „Eredeti” módban, közben két hálózatszakadás | ✅ a kész fájl SHA-256-ja megegyezik a számítógépen letöltöttével |
| 9 | Drive-videó a megszokott módon (360p, MP4) | ✅ |
| 10 | Angol felület, sötét téma | ✅ |
| 11 | A kiadott, aláírt (R8) 0.2.0 a 0.1.0-ra frissítve: mappa, dokumentum, Drive-videó | ✅ a beállítások megmaradnak; a videó első letöltése egy hálózatváltás miatt megszakadt (lásd lent), újrapróbálva sikeres |
| 12 | Google letöltési korlát alatt álló videó (élesben) | ✅ „Eredeti” módban érthető üzenet; „Videó” módban a yt-dlp-vel letölthető |

Nem tesztelt: valódi telefon; ékezetes nevű Drive-fájl élesben (csak egységteszt); jogosultság miatt elutasított
fájl élesben (nem volt ilyen próbafájl); `resourcekey`-es régi link.

Ismert korlát (0.1.0 és 0.2.0): hálózatváltáskor a yt-dlp-s letöltés „A művelet nem sikerült” hibával megáll; lásd a 6. pontot.

## 6. Hálózatkiesés letöltés közben (0.2.1, 2026-12-30)

Környezet: mint az 5. pontban; a kiesést repülőgép mód adta. 41 egységteszt, mind sikeres (2 új: a yt-dlp kettétört
hibasorának olvasása, az újrapróbálás beállításai).

| # | Teszt | Eredmény |
|---|---|---|
| 1 | Kiindulás: a kiadott 0.2.0, 23 s kiesés | ❌ 6 s-on belül „A művelet nem sikerült” (az 5 próbálkozás szünet nélkül elfogyott) |
| 2 | Drive-videó 360p, 21 s kiesés | ✅ „Újracsatlakozás”, majd folytatás; a fájl mérete azonos a zavartalan letöltésével, hibátlanul dekódolható |
| 3 | Részletletöltés (FFmpeg), 20 s kiesés | ✅ folytatja; a 23 s-os részlet hossza pontos, hibátlanul dekódolható |
| 4 | Drive-fájl (499 MB), 40 s és több rövid kiesés | ✅ onnan folytatja, ahol tartott |
| 5 | Megszakítás várakozás közben | ✅ azonnal leáll, nem marad félkész fájl |
| 6 | Tartós netkimaradás | ✅ kb. két perc után „Nincs internetkapcsolat”; az „Újra” gomb elölről indítja |
| 7 | Az aláírt (R8) 0.2.1 a 0.2.0-ra frissítve: mappa, majd Drive-videó 480p 20 s kieséssel | ✅ folytatja; a fájl mérete azonos a zavartalan letöltésével |

Nem tesztelt: valódi telefon valódi Wi-Fi → mobilnet váltása; YouTube-letöltés kieséssel (ugyanaz a yt-dlp-letöltő); HLS-darabos
letöltés. A link elemzése nem próbálkozik magától újra: ott az „Újra” gomb látszik.
