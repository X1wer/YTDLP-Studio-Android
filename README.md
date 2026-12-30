# YTDLP Studio Androidra

**Magyar** · [English](README.en.md)

Ingyenes videó-, hang- és feliratletöltő Android-telefonra, a [yt-dlp](https://github.com/yt-dlp/yt-dlp)
alapján. A [YTDLP Studio](https://github.com/X1wer/YTDLP-Studio) számítógépes változat telefonos
testvére: ugyanaz a tudás, érintőképernyőre tervezve. A felület **magyar és angol** nyelvű.

<p>
  <img src="docs/screenshots/download-hu-light.png" width="240" alt="Letöltés">
  <img src="docs/screenshots/options-hu-light.png" width="240" alt="Beállítások a letöltéshez">
  <img src="docs/screenshots/download-en-dark.png" width="240" alt="Sötét téma, angol felület">
</p>

> Csak olyan tartalmat tölts le, amelyhez jogod van (saját, szabad licencű, vagy a szolgáltató
> engedélyezi). Az alkalmazás nem kerüli meg a DRM-védelmet.

## Tudnivalók

- **Videó** MP4, MKV vagy WebM formátumban, a választott minőségben (4K/8K-ig, ha elérhető).
  Becsült méret letöltés előtt.
- **Csak hang**: MP3, M4A, AAC, Opus, FLAC, WAV vagy az eredeti sáv, borítóképpel és adatokkal.
- **Csak felirat**: SRT vagy VTT.
- **Feliratok**: eredeti, automatikus (beszédfelismeréses) és automatikusan fordított; egyszerre
  több nyelv, kereséssel és típusszűrővel; külön fájlként vagy a videóba ágyazva, nyelvi címkével.
- **Több nyelvű hangsávok** (szinkronok): egy vagy több sáv; több sáv egy MKV-fájlban. „AI-szinkron”
  felirat csak akkor jelenik meg, ha a YouTube így jelöli.
- **Vágás**: csúszka két fogóval, időmezők, fejezetválasztó. Csak a kijelölt szakasz töltődik le,
  a feliratok időzítése is igazodik. Gyors vagy pontos (újrakódoló) vágás.
- **Lejátszási listák és csatornák**: listanézet kijelöléssel és kereséssel, almappa, sorszámozás,
  kíméletes tempó.
- **Google Drive**: bármilyen, linkkel megosztott fájl (PDF, ZIP, kép, dokumentum, APK…) és egész
  mappa, eredeti formában; a Google-dokumentumok, -táblázatok és -diasorok Word/Excel/PowerPoint-
  vagy PDF-fájlként. Videónál a minőségválasztás mellett az eredeti fájl is kérhető.
- **Letöltési sor**: „Letöltés most” vagy „Sorba állítás”; haladás, sebesség, hátralévő idő,
  megszakítás, újrapróbálás, megnyitás, megosztás; a figyelmeztetések és hibák lenyithatók.
  A letöltés a háttérben is folytatódik (értesítés mutatja), és kivárja a rövid netkimaradást.
- **Megosztás**: a YouTube-alkalmazásban vagy a böngészőben **Megosztás → YTDLP Studio**, és az
  elemzés azonnal indul.
- **yt-dlp frissítése** az alkalmazásból (Stable vagy Nightly), SHA-256-ellenőrzéssel, próbafuttatással
  és visszaállítható előző verzióval.
- Mentés a **Download/YTDLP Studio** mappába (engedély nélkül), vagy bármely választott mappába.
- Világos/sötét téma, opcionálisan a háttérkép színeivel (Android 12+); „csak Wi-Fi-n” letöltés.
- **Nincs reklám, követés vagy telemetria.** Hálózati kapcsolat csak a megnyitott linkekhez és –
  kérésre – a GitHub hivatalos kiadási oldalaihoz.

## Telepítés

A Google Play nem enged YouTube-letöltőt, ezért az alkalmazás APK-fájlként érhető el.

1. Nyisd meg a [Releases](https://github.com/X1wer/YTDLP-Studio-Android/releases) oldalt a telefonon.
2. Töltsd le a megfelelő fájlt:
   - **`…-arm64-v8a.apk`** – szinte minden mai telefonhoz (ezt válaszd, ha nem tudod),
   - `…-armeabi-v7a.apk` – régebbi, 32 bites telefonokhoz,
   - `…-universal.apk` – minden telefonon működik, de nagyobb.
3. Nyisd meg a letöltött fájlt. Ha a telefon kéri, engedélyezd a böngészőnek az „ismeretlen
   alkalmazások telepítését”, majd koppints a **Telepítés** gombra.
4. Első indításkor a program néhány másodperc alatt előkészíti a yt-dlp-t, majd felajánlja a
   frissítését – érdemes elfogadni.

Követelmény: **Android 10** vagy újabb. Az APK-k SHA-256-összegei a kiadás
`…-SHA256SUMS.txt` fájljában vannak.

## Használat

1. A YouTube-alkalmazásban (vagy a böngészőben) koppints a **Megosztás → YTDLP Studio** elemre –
   vagy másold ki a linket, és az alkalmazásban koppints a **Beillesztés** gombra.
2. **Mit szeretnél letölteni?** – *Videó*, *Csak hang* vagy *Csak felirat*, majd a formátum és a
   minőség.
3. Ha kell: **hangsávok**, **feliratok** (*Feliratok kiválasztása*), **Csak egy részlet letöltése**.
4. **Letöltés most** vagy **Sorba állítás**. A kész fájlt a **Letöltések** fülön nyithatod meg (▶)
   vagy oszthatod meg.

## Google Drive-fájlok

Oszd meg vagy illeszd be a fájl vagy a mappa Drive-linkjét, ugyanúgy, mint egy videóét. Mappánál
kijelölheted, melyik fájlok kellenek; az almappák koppintásra nyílnak meg.

- Csak olyan fájl tölthető le, amelynél a megosztás beállítása **„Bárki, aki rendelkezik a linkkel”**.
  Az alkalmazás nem kezel bejelentkezést, és nem kerüli meg a megosztási korlátozásokat.
- Ha megszakad a kapcsolat, a letöltés onnan folytatódik, ahol tartott.
- Sokak által letöltött fájlnál a Google átmenetileg (legfeljebb kb. egy napra) korlátozhatja a letöltést.

## Robotellenőrzés és „túl sok kérés”

A YouTube korlátozza, hány kérést fogad el egy hálózatról rövid idő alatt. Sok elemzés vagy
letöltés után ideiglenesen „robotellenőrzést” kérhet, vagy 429-es hibát ad; ez általában
perceken–órákon belül magától megszűnik.

- Egy letöltés csak az elemzéskor fordul a YouTube-hoz; maga a letöltés az elemzés adatait
  használja. A lejátszási listák kíméletes tempóban töltődnek.
- Korlátozáskor az adott oldal letöltései 15 percig várnak (visszaszámlálással és „Folytatás most”
  gombbal), majd az érintett letöltést egyszer automatikusan újrapróbálja. Más oldalak letöltését
  ez nem érinti.
- Az ellenőrzést az alkalmazásból nem lehet elvégezni: a YouTube a letöltőknek nem küld
  kitölthető ellenőrzést, csak elutasítja a kérést. A program ezt nem próbálja megkerülni.
- Az automatikusan fordított feliratokat a YouTube jelenleg gyakran nem adja ki; a videó ettől
  még letöltődik, a hiányzó feliratot a letöltési kártya megmagyarázza.

## Ismert korlátok

- Korhatáros és csak tagoknak szóló videókhoz bejelentkezés kellene; ezt a telefonos változat nem
  kezeli (a számítógépes a böngésző sütijeit használhatja).
- A gyors vágás a legközelebbi kulcskockánál kezdődhet; a pontos vágás újrakódol (lassabb).
- Élő közvetítés nem vágható.
- Az alkalmazás csak saját kulccsal aláírt, nem a Play Áruházból származik.

## Fordítás forrásból

Követelmények: Android Studio (a JDK-jával) vagy JDK 17+, Android SDK 37.

```powershell
build\build_android.ps1
```

A szkript lefuttatja az egységteszteket, első alkalommal létrehoz egy aláírókulcsot a
`%USERPROFILE%\.ytdlp-studio-android` mappában (a jelszó véletlenszerű, és csak Windows
DPAPI-val titkosítva kerül lemezre), majd a `dist` mappába teszi az aláírt APK-kat és az
ellenőrzőösszegeket. **Erről a mappáról készíts biztonsági mentést**: a kulcs nélkül a telepített
alkalmazás nem frissíthető, csak újratelepíthető.

Tesztek és hibakereső változat:

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

Felépítés: `core` – platformfüggetlen logika (linkek, formátumválasztók, feliratok, hibák,
haladás; JVM-en tesztelve), `engine` – a yt-dlp/FFmpeg futtatása, mentés, frissítő, `queue` –
letöltési sor, háttérszolgáltatás, értesítések, `ui` – Jetpack Compose felület.

## Licenc

Az Android-változat **GNU GPL v3** licencű (lásd [LICENSE](LICENSE)), mert a beépített
[youtubedl-android](https://github.com/yausername/youtubedl-android) futtatókörnyezet is GPL v3.
A számítógépes YTDLP Studio továbbra is MIT licencű.

| Összetevő | Feladat | Licenc |
|---|---|---|
| YTDLP Studio Androidra | az alkalmazás | GPL v3 |
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) | elemzés és letöltés | Unlicense |
| [youtubedl-android](https://github.com/yausername/youtubedl-android) 0.18.1 | Python + yt-dlp Androidon | GPL v3 |
| [FFmpeg](https://ffmpeg.org/) (Termux-build) | összefűzés, átalakítás, vágás | GPL v3 |
| Python (Termux-build) | futtatókörnyezet | PSF |
| [QuickJS](https://bellard.org/quickjs/) | YouTube JavaScript-ellenőrzések | MIT |
| AndroidX, Kotlin, kotlinx, Material Icons | felület, futtatókörnyezet | Apache 2.0 |

A licencszövegek a [docs/licenses](docs/licenses) mappában és az alkalmazásban
(Beállítások → Licencek) is megtalálhatók.
