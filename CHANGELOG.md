# Változásnapló / Changelog

## 0.2.1 – 2026-12-30

- **A letöltés kivárja a hálózatváltást** (pl. Wi-Fi → mobilnet) és a rövid netkimaradást: kb. két percig
  egyre hosszabb szünetekkel próbálkozik újra, és onnan folytatja, ahol tartott. Eddig egy pillanatnyi
  kiesés is leállította. A részletletöltés (vágás) kb. egy percig vár.
- Várakozás közben „Újracsatlakozás” látszik; ha a net tartósan hiányzik, a hibaüzenet ezt mondja ki
  („Nincs internetkapcsolat”) az eddigi „A művelet nem sikerült” helyett.
- *Downloads now survive network switches and short outages, and report a missing connection clearly.*

## 0.2.0 – 2026-12-30

- **Google Drive-fájlok**: bármilyen, linkkel megosztott fájl letölthető (nem csak videó), eredeti
  formában; a Google-dokumentumok, -táblázatok és -diasorok DOCX/XLSX/PPTX vagy PDF formátumban.
- **Google Drive-mappák**: fájlonkénti kijelölés, keresés, megnyitható almappák, mentés a mappa
  nevével azonos almappába.
- Drive-videónál új „Eredeti” mód: a feltöltött fájl átalakítás nélkül. Ha a yt-dlp egy Drive-videót
  nem tud megnyitni, az eredeti fájl akkor is letölthető.
- Megszakadt kapcsolat után a Drive-fájl letöltése onnan folytatódik, ahol tartott; a kész fájl
  mérete ellenőrzött. Érthető hibaüzenet nem megosztott fájlnál és a Google letöltési korlátjánál.
- *Google Drive: any file shared by link, folders, and Google documents as Office or PDF files; an
  “Original” mode for Drive videos; interrupted downloads resume.*

## 0.1.0 – 2026-11-09

Az első Android-kiadás. / First Android release.

- A számítógépes YTDLP Studio 0.3.0 funkciói telefonra tervezve: videó, csak hang, csak felirat;
  formátum és minőség; több nyelvű hangsávok; eredeti, automatikus és fordított feliratok
  (kereséssel, típusszűrővel, beágyazással); vágás csúszkával, időmezőkkel és fejezetválasztóval;
  lejátszási listák és csatornák; letöltési sor háttérszolgáltatással és értesítésekkel.
- Megosztás fogadása: YouTube / böngésző → Megosztás → YTDLP Studio.
- Mentés a Download/YTDLP Studio mappába (engedély nélkül) vagy választott mappába; ütközésmentes
  nevek a videónak és a hozzá tartozó feliratoknak együtt.
- yt-dlp-frissítés az alkalmazásból (Stable/Nightly) SHA-256-ellenőrzéssel (hivatalos
  SHA2-256SUMS és GitHub-kivonat), próbafuttatással és visszaállítással; figyelmeztetés, ha a
  telepített yt-dlp 45 napnál régebbi.
- Korlátozás (429 / robotellenőrzés) esetén csak az érintett oldal letöltései várnak 15 percet,
  majd egy automatikus újrapróbálás; érthető magyarázat, lenyitható technikai részletek.
- Magyar és angol felület, nyelvváltás újraindítás nélkül; világos/sötét téma, dinamikus színek.
- Csak Wi-Fi-n letöltés; részletes napló (másolható, megosztható); licencek az alkalmazásban.
- A számítógépes változathoz képest javítva: a WebVTT-feliratok STYLE/REGION blokkjai vágáskor
  megmaradnak; üres (a kijelölt szakaszban szöveget nem tartalmazó) feliratfájl nem kerül mentésre.
- Licenc: GNU GPL v3 (a youtubedl-android futtatókörnyezet miatt).
