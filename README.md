# Radio+ TV 2.4 – SAMOSTOJNA TESTNA IZDAJA
24. 12. 2026

Ta projekt ne odpira spletne različice Radio+ in ne uporablja Netlifyjevih funkcij. Vmesnik, 132 postaj in 122 slikovnih datotek so znotraj APK-ja. 125 postaj ima svoj ali družinski logotip; sedem postaj ima začasno generično ikono. Baza izhaja iz združene 3.8.0, s primarnimi in rezervnimi URL-ji (VIR_POSTAJ.json in assets/catalog.json). Ne nadomešča spletnega Radio+.

## Varno testiranje
Ime na TV: Radio+ TV 2.4. Paket: si.radioplus.tv.standalone. VersionCode 7, versionName 2.4.
Namesti se POLEG stare aplikacije, tako da ostaneta stara namestitev in njeni podatki nedotaknjeni. Priljubljene stare izdaje se ne prenesejo samodejno. Privzeta država je Slovenija. Nove priljubljene in zatemnitev se shranjujejo lokalno.

## Izdelava APK prek GitHub Actions
POMEMBNO: uporabnikova zbirka logotipov in postaj je namenjena osebni uporabi; za javno deljenje je potreben dogovor z imetniki pravic. Uporabi NOV ZASEBNI (Private) repozitorij, npr. radio-plus-tv-standalone. Ne objavljaj APK-ja ali logotipov javno brez dovoljenja.
1. ZIP razpakiraj.
2. V zasebni repo naloži vsebino korenske mape, ne ZIP-a/ne dodatne nadmape.
3. Preveri app/src/main/assets/logos/, app/build.gradle in .github/workflows/build-apk.yml.
   Če GitHub pri nalaganju skrije mapo .github, jo ustvari z Add file > Create new file:
   kot ime napiši .github/workflows/build-apk.yml, prilepi vsebino iz ZIP-a in Commit changes.
4. Actions > Izdelaj Radio Plus TV 2.4 APK > Run workflow (ali počakaj na samodejni push).
5. Ko je izvedba zelena, odpri izvedbo > Artifacts > Radio_Plus_TV_2.4_APK.
6. Razpakiraj artifact ZIP. V njem je Radio_Plus_TV_2.4.apk.
7. Prekopiraj ga na TV prek USB ali Downloaderja z lastnega lokalnega računalnika/strežnika.
   GitHub zasebni artifact ni javna neposredna povezava za aplikacijo Downloader.
   V namenski mapi, ki vsebuje samo APK, lahko na svojem Linux računalniku zaženeš:
   python3 -m http.server 8765 --bind TVJU_DOSEGLJIV_LAN_IP
   (nadomesti z lokalnim IP-jem računalnika; TV in računalnik naj bosta v istem zaupanja vrednem omrežju).
   V Downloader vpiši http://LAN_IP:8765/Radio_Plus_TV_2.4.apk.
   Na TV dovoli nameščanje neznanih aplikacij le za Downloader, če je potrebno; po namestitvi pravico odvzemi.
   Strežnik po prenosu ustavi s Ctrl+C. Brez javnega port-forwardinga ali odprtega dostopa do interneta.

## Funkcije
- 2 stolpca po 5 postaj, 600 px naslovnica pri 1920 × 1080; na manjših zaslonih se prilagodi.
- Kratek OK = izberi predvajaj/pavza, dolg OK ali MENU = priljubljena zvezdica.
- Puščice in CH+/CH- = listanje, LIVE le na aktivni postaji.
- Menija Priljubljene/Vse postaje in Države spodaj levo, ura spodaj desno.
- Samodejni celozaslonski predvajalnik po 60 s dejanskega predvajanja: dinamično ozadje, ura zgoraj desno, vizualni equalizer (ni merilnik dejanskega zvoka), zatemnitev s puščicama gor/dol, periodičen zamik proti trajnemu odtisu.
- HOME: predvajanje naj ostane aktivno v Android foreground service. Dvakrat BACK: ustavitev in izhod.
- Izbor drugih držav: Radio Browser, razvrščanje po klikih, shranjevanje zadnje dobljene baze teh držav. Internet je potreben za osvežitev.
- Native ExoPlayer (AndroidX Media3 1.6.1), MP3/AAC/Ogg/HLS skladno s podprtimi kodeki, razreševanje PLS/M3U, preklop na naslednji vir ob napaki/timeoutu, brez WebView zvoka.
- Izvajalec in naslov prek ICY oziroma metapodatkov predvajalnika, pomožni JSON tam, kjer postaja daje pravilno identificiran vir. Apple iTunes iskanje naslovnice 600 × 600, natančno ujemanje izvajalca in skladbe, sicer postajni logotip.
- HTTP radijski tokovi so dovoljeni, ker so del dobavljene zbirke; HTTP ni šifriran. Za HTTPS se certifikati preverjajo normalno. Ne nameščaj certifikatov MITM.

## Kaj je bilo preverjeno in kaj še ne
- 132 zapisov postaj, 132 z vsaj enim URL-jem; 14 strani, en Val 202.
- 125 postaj z lokalnim posameznim ali družinskim logotipom (122 lokalnih datotek); 7 generičnih: Radio Meteor, Radio Nula Organic, Radio Nula Beatz, Radio Nula Classics, Retro Radio, Juboks Radio, InFire Radio.
- Simulirani UI testi Chromium pri 1920×1080, 1280×720, 960×540: navigacija, strani, zvezdice, trajnost priljubljenih, izbiranje držav, vrstni red, predvajaj/pavza prek simuliranega native bridge, naslovnica, fullscreen, zatemnitev; brez napak JavaScript.
- Java datoteke so prestale sintaktičen pregled JDK. Android SDK/Gradle v okolju nista na voljo; dejanske kompilacije Android APK in preizkusa Android TV ni bilo.
- Noben dejanski zaščiten radijski zvok ni bil prenesen ali predvajan pri testih. Delovanje vseh URL-jev, pridobivanje vseh naslovnic ter odprava cukanja ob HOME/screensaver niso potrjeni.
- Popravki ne posegajo v obstoječi WEB 3.8.0 ali Netlify.

## Test na TV po namestitvi
1. Radio+ TV 2.4 se mora odpreti in pokazati 132 postaj, tudi če je produkcijska spletna različica stara.
2. Izberi Fantasy, Aktual, Capris, Radio 1, Best FM, Center; preveri zvok, menjavo, izvajalca/skladbo in naslovnico.
3. Poskusi še postajo, ki ima le HTTP ali PLS. Če ni dosegljiva, zapiši njeno ime; v aplikaciji se pokaže stanje povezave.
4. Drži OK na kartici, zvezdica se mora takoj obarvati; zapri/odpri aplikacijo in preveri priljubljene.
5. Poslušaj vsaj 3 minute, pritisni HOME in poslušaj vsaj 3 minute. Ponovi z ohranjevalnikom zaslona na TCL, Sony in Android boxu. Če zvok cuka, zabeleži katero napravo in postajo.
6. Ustavi z dvojno tipko BACK, ali z OK na aktivni kartici. Ne briši stare TV različice, dokler nova ni potrjena.
