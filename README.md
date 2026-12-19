# Nova Client

Lightweight PvP & DonutSMP client za **Minecraft 26.2 (Fabric)**, navdihnjen s Kuro / Prestige Client.
Vsa koda in ikone v tem projektu so originalne; pisave so SIL OFL (glej spodaj).

> Delovno ime **Nova** (`dev.nova.client`, mod id `nova`) — lahko ga kadarkoli preimenuješ.

---

## Prenos (Nova Client Setup) in GitHub

- **Nova Launcher Setup za prijatelje (brez Jave, Gradla ali Fabric installerja):** prenesi `NovaClient-Friend.zip` z zavihka **[Releases](https://github.com/ProredniEnder/NovaClient/releases)**. V zipu je `NovaLauncher.jar`, mod Nova, Fabric API, performance moduli, prenosni Java 25 runtime in `Start Nova.bat`; ob prvem zagonu se odpre Setup Wizard.
- **Celoten izvorni kod:** ta repozitorij — mod (`src/`), launcher (`launcher/src/`, `launcher/resources/`), Gradle konfiguracija in skripte (`make-friend.ps1`, `launcher/build.bat` ...).
- **Build iz kode:** potrebuješ **JDK 25** (npr. Temurin 25) in nastavljen `JAVA_HOME` (ali vpiši pot v `org.gradle.java.home` v `gradle.properties`). Nato:
  - `gradlew build` — zgradi `build/libs/nova-client-0.1.0-alpha.jar`
  - `launcher\build.bat` — zgradi `launcher\NovaLauncher.jar`
  - `make-friend.bat` — sestavi prenosni paket `dist\NovaClient\` in `dist\NovaClient-Friend.zip`

---

## Kaj je notri

### UI (kot Kuro / Prestige)
- **Pisave:** **Nunito** (SemiBold/ExtraBold) za ves UI + **Crimson Text Italic / Bold Italic** za poševne serif naslove strani ("Base Finding Modules", "Themes" ...). Vse so vnaprej izrisani anti-aliased bitmap atlasi (`assets/nova/fonts/*.json`, PNG v `textures/gui/`), tintani z barvo teme.
- **Anti-aliased zaobljeni vogali** (9-slice teksture `round_xs/sm/lg`), **mehke sence** (`shadow.png`) in **vektorske line ikone** (`icons.png`, 26 ikon v stilu reference: eye, crossed swords, chevrons, person, house, wrench, sliders, palette, folder, keyboard, crown, list/grid, chevron ...).
- **ClickGUI** (desni **Shift**, dela tudi na title screenu):
  - steklen temen panel s stranico (sidebar) z lastnim obrobljenim panelom, krono in napisom `Nova / RELEASE 0.1.0`;
  - sekciji **MODULES**: All, Render, Combat, Movement, Player, Base Finding, Misc; **GENERAL**: Settings, Themes, Configs, Keybinds, Mods (s števci modulov);
  - iskalnik (gladek lasten izris + utripajoč kazalec), filtri **All / Enabled**, preklop pogleda **lista / mreža (grid)**;
  - kartice modulov: ime (Nunito ExtraBold), opis, toggle stikalo in chevron za nastavitve; klik na kartico v grid pogledu jo odpre v list pogledu;
  - gladke animacije (odpiranje, hover, toggle, razširjanje, smooth scroll, slide-in strani, drseč poudarjen pill v sidebaru, prelivanje barv teme 280 ms);
  - **sub-pikselno izrisovanje besedila** (vsak glif v lastni matriki → črke ne poskakujejo gor/dol) in popravljeni artefakti (beli kvadratki pri highlightu logotipa in mreži HUD editorja).
- **UI Scale (novo):** v **Settings → Interface → UI Scale** z gumboma `-` / `+` (70 %–150 %, korak 5 %; klik na odstotek = reset na 100 %) spremeniš velikost **celega UI**: ClickGUI, HUD elementi, toasti in SusChunks overlay. Vrednost se shrani v `config/nova/config.json` (`uiScale`).
- **10 tem**: Vault, Cobalt, Mauve, Sage, Sand, Ink, Wine, Plum, Ember, Ocean.
- **HUD Editor** (levi **Alt**) in **HUD** (gladka pisava, mehke sence): Watermark, ArrayList, Info (FPS/PING/COORDS), **Donut Region** (9×9 region mapa), **Base Radar**, **Sus Chunks** (lista sumljivih chunkov), **Staff Online** (osebje, zaznano s Staff Detectorjem).
- **Toast notifikacije**: kompaktne, slide-in, z line ikonami.

### Vizualne teme — skybox, Home in Loading screen (novo)
- **8 vizualnih tem** (ločeno od 10 barvnih palet UI): **Nebula Night**, **Aurora Veil**, **Moonlit Peaks**, **Void Storm** (nočne) ter **Zenith Day**, **Golden Hour**, **Alpine Morning**, **Sakura Dawn** (dnevne). Vsaka ima **dva skyboxa (dan + noč)** — proceduralno generirani equirect teksturi (`assets/nova/textures/environment/sky/<id>_day.png` in `_night.png`, 1536×768) ter lastno ozadje za Home/Loading (`assets/nova/textures/gui/visuals/bg_<id>.png`, 1344×768).
- **Animacije skyboxov** (novo):
  - nebo se počasi vrti (oblaki/ozvezdja drsijo; hitrost je odvisna od teme) in rahlo utripa;
  - **utrinki (shooting stars)**: na nočni strani neba občasno švigne komet z repom (proceduralna tekstura `shooting_star.png`) — pri vseh temah razen nevihte;
  - **sonce in luna sta del skyboxa**: vanilla sonce/luna/zvezde in sunrise fan so skriti, ko je custom skybox aktiven; vsaka dnevna tekstura ima svoje sonce, vsaka nočna pa luno (polna ali crescent, npr. Nebula Night, Void Storm, Sakura Dawn);
  - **Void Storm**: temačni neurijni skybox s **pravim dežjem v svetu** (mixin v `WeatherEffectRenderer` doda deževne stolpce v svet okoli igralca — nič ni prilepljeno na zaslon; deluje tudi ko strežnik nima dežja) ter **strelami** (2 proceduralna bliska na 128×512 teksturah `lightning_bolt*.png`, dvojni pulz vsakih ~4,6 s, osvetli nebo in meglo).
- **Custom Skybox**: v Overworldu zamenja vanilla sky disc in zvezdno polje s kupolo (56×16 segmentov, polmer 100) prek vanilla `END_SKY` pipeline-a — brez lastnih shaderjev. Dnevna in nočna tekstura se ob sončnem vzhodu/zatonu gladko prelivata (alpha crossfade prek ColorModulatorja), `FogRenderer` pa obarva meglo v barvo horizonta teme. Deluje samo v Overworldu (Nether/End ostaneta vanilla); izklop z *Custom Skybox*.
- **Sky Time**: `AUTO` (sledi uri sveta), `DAY` ali `NIGHT` (prisilni predogled).
- **Nova Home**: ob vklopljenem *Custom Home* zamenja vanilla TitleScreen z lastnim glavnim menijem — ozadje izbrane teme z počasnim panom in animiranimi utrinki (zvezdice za nočne teme), veliki naslov *Nova Client* (Crimson Text Italic), gumbi **Singleplayer / Multiplayer / Nova Client / Options / Quit Game** (Enter = Singleplayer) ter kartica **VISUALS 01 / 08** s predogledom, opisom in gumbi ◀ ▶ za takojšnjo menjavo teme (ter *Customize* → ClickGUI Visuals). Vrne se tudi po zaprtju ClickGUI-ja (Esc).
- **Nova Loading Screen**: med povezovanjem na strežnik (`ConnectScreen`) in nalaganjem sveta/terena (`LevelLoadingScreen`) se izriše celozaslonski zaslon v izbrani temi: mehka meglica/ozadje, lebdeči **Nova emblem** (nova zvezda z orbito), tanka elipsa, razmaknjen napis **NOVA**, vrstica napredka in `LOADING — xx%` (dejanski odstotek pri nalaganju sveta, animiran približek pri povezovanju).
- **ClickGUI → Visuals** (nova stran v sidebaru): hero baner z umetnino trenutne teme in oznako `VISUALS 01 / 08`, mreža 8 kartic (predogled, ime, NIGHT/DAY, opis), ter stikalne/cyclic možnosti: *Custom Skybox*, *Sky Time*, *Custom Home*, *Custom Loading Screen*. Shrani se v `config/nova/config.json` (`visualTheme`, `customSky`, `skyTime`, `customHome`, `customLoading`).
- **Nova ikona in branding**: nova originalna ikona (nova zvezda z orbito na vijoličnem vesoljnem ozadju, obroč za zvezdo — brez belega reza) — `icon.png` / `icon.ico` v modu in launcherju; bližnjici na namizju in v projektu uporabljata `launcher/resources/assets/nova-client.ico` (novo ime datoteke, da Windows ne kaže stare predpomnjenje ikone). Emblem (bela nova zvezda) se uporablja tudi v naslovni vrstici launcherja, v sidebaru ClickGUI-ja (namesto stare krone), v HUD watermarku ter na Home/Loading zaslonu. Ce Windows na namizju se vedno kaze staro ikono, klikni na namizje in pritisni F5 (osvezi predpomnilnik ikon).
- **Mipmapped pisave**: vsaka pisava ima 7 vnaprej pečenih atlasov (em 88, 64, 44, 32, 22, 16, 11 px; `font_*_NN.png`); `NovaFont` glede na fizikalno gostoto pik (GUI scale × UI scale × pose) izbere najbližji atlas, zato besedilo ni ne zamegljeno ne „blocky“ pri nobeni velikosti okna. Launcher izrisuje UI v fizikalnih pikah (HiDPI 1.25×/1.5×), zato tudi tam pisave in oblike niso zamegljene.

### Moduli
| Kategorija | Moduli |
|---|---|
| Combat | Auto Clicker, Trigger Bot, Aim Assist, **Crystal Aura**, **Anchor Aura**, **Auto Totem** (novo) |
| Movement | Sprint |
| Render | Fullbright (lightmap mixin — ne kvari `options.txt`), Zoom, **Slow Hand**, **Player ESP** (novo), **Trajectories [BETA - inactive]** |
| Misc | **FPS Boost**, **DonutSMP Mode**, **Bypass**, **Auto Armor** (novo), **Fast Place** (novo), **Fast EXP** (novo), **Auto Tool** (novo), **Nova Sounds** (novo — glasba + SFX), **Nova Pause** (novo — custom Esc meni + Spotify) |
| Base Finding | **BaseHunter**, **Sus Chunks [BETA - inactive]**, **Chunk Loader [BETA - inactive]**, **Storage ESP**, **Block ESP**, **Item ESP**, **Netherite Finder**, **Spawner Finder** (novo), **Portal Finder** (novo), **Stash Finder** (novo) |
| Player | **Free Look**, **Staff Detector** (oba nova) |

### FPS Boost
En vklop zniža zahtevne vanilla nastavitve in jih ob izklopu povrne: Particles → Minimal, Clouds → Off, View Bobbing → Off, Entity Shadows → Off, Smooth Lighting (AO) → Off, Vignette → Off, Entity Distance → 60 %, Clamp Render Distance → 8 chunkov. Plus 9 kuriranih performance modov (Sodium, Lithium, FerriteCore, ImmediatelyFast, EntityCulling, MoreCulling + Cloth Config, Krypton, BadOptimizations), nameščljivih v **Mods** tabu ali z `installPerfMods` / `installClient`.

### Base Finding: BaseHunter + tockovni finderji (Sus Chunks, Chunk Loader in Trajectories so BETA)
- **Underground Only (BaseHunter, privzeto vklopljeno) / Only Below Ground (Sus Chunks, privzeto IZKLOPLJENO):** če je vklopljeno, scanner prešteje samo bloke **strogo pod naravno površino tal** — za vsak stolpec chunka (`GroundUtil.surfaceMap`) poišče najvišji naravni terenski blok in šteje le bloke pod njim. Pri Sus Chunks je privzeto izklopljeno, da ocenjuje **vse, kar strežnik res pošlje** (površinske sledi + odmaskirane podzemne bloke) — enako kot delujoči DonutSMP chunk finderji (Kuro, Glazed, Wizzy, Krypton).
- **BETA moduli (Sus Chunks, Chunk Loader, Trajectories)**: ostanejo na seznamu modulov z oznako **BETA** (`isBeta()`), vendar so **neaktivni** - klik na stikalo ne vklopi modula (prikaze se obvestilo *Beta - currently inactive*), `SusChunksModule` ne skenira in ne rise overlaya/HUD najdb, `ChunkLoaderModule` ne prepisuje movement paketov, ne blokira chunk paketov in ne zaznava teleportov. **Trajectories (pearl throw)**: napoved leta in pristanka biserov je odstranjena; modul je BETA in neaktiven, zato se ne izrise ne pot ne marker pristanka. Stari shranjeni cache lahko pocistis z `/nova sus clear`; `/nova sus` vrne opozorilo, da je modul v beta fazi. DonutSMP Mode preseta Sus Chunks ne vklaplja vec.
- **Spawner Finder (novo)**: skenira nalozene chunke v radiju (privzeto 8 ch) in najde **monster spawnerje, trial spawnerje in vaulte**; marker shrani v `config/nova/finders.json` (loceno po strezniku in dimenziji) ter poslje chat/toast s koordinatami. Nastavitve: Scan Radius, Only Below Ground (privzeto ON), Chat Alert, Toast Alert.
- **Portal Finder (novo)**: najde **Nether portale** (`nether_portal`) in **End portal frame** bloke; zabelezi sredinske koordinate in Y razpon. Privzeto gleda tudi nad zemljo (Only Below Ground = OFF). Shrani v `finders.json`.
- **Stash Finder (novo)**: v chunku presteje zabojnike (chest, trapped chest, barrel, ender chest, hopper, dispenser, dropper, shulker box - shulker box steje kot 2) in oznaci chunk, ko vsota doseze *Min Containers* (privzeto 4, obseg 2-20). Privzeto samo pod zemljo. Shrani v `finders.json`.
- **Ukazi zanje**: `/nova finders` (ali `/nova finders spawner|portal|stash`) izpise najblizje markerje na tem strezniku, `/nova finders clear` (ali s tipom) jih pobrise. BaseHunter ima dodatno nastavitev **Workstations** (crafting table, smithing table, grindstone, stonecutter, loom, cartography table, fletching table, lectern, composter) in prepozna crafter, trial spawner, vault ter decorated pot.
- **BaseHunter**: oceni *base potential* chunka iz shrambe, redstone, craftanih čebelnjakov, farm in globokih luči (pod zemljo); ko score preseže *Min Score* (default 16), pošlje koordinate v chat + toast in bazo shrani v `config/nova/bases.json`. Ukaza `/nova bases` in `/nova bases clear`.
- **Sus Chunks (novo)**: poišče **sumljive chunke** in za vsakega izračuna **odstotek verjetnosti (0–99 %)**, da je v njem baza:
  - točke po kategorijah: `machines` (hopperji, pistoni, opazovalci, peči, enchant mize, redstone ... do +85), `storage` (chesti, shulkerji, barrel, ender chest ... do +70), `built blocks` (deske, stopnice, plošče, steklo, beton, opeke, železni bloki ... do +55), `light` (umetne luči pod Y 0, do +25), `farms` (čebelnjaki, honey block, melone/buče, do +25);
  - odstotek: `100·(1 − e^(−točke/45))`, omejeno na 99 %; če ni nobenega stroja ali shrambe (samo grajeni bloki, npr. vas), je odstotek največ 34 %;
  - oznake: **Very likely base** (≥85 %), **Likely base** (≥65 %), **Suspicious chunk** (≥45 %), **Possible activity** (≥25 %);
  - **3D overlay** kot na referenci: roza obris chunka v svetu, plavajoča kartica (`Very likely base 95%`, smer+razdalja, napredek in razčlenitev `+70 storage 24`, `+55 built blocks 321`, ...), HUD lista **Sus Chunks** in pill `Base 95% / 25m N` nad hotbarom;
  - **Look-at panel (novo)**: ko s križcem gledaš flagged chunk (žarek pogleda zadene stolpec chunka; tolerance do `maxY + 40`), se za Sus Chunks izriše detajlni panel z obročem in razčlenitvijo točk, za **BaseHunter** pa le **majhen kompakten čip** na vrhu zaslona (score, razdalja + smer, X / Y razpon / Z). Okvir gledanega chunka se medtem odebeli/poudari;
  - **Prenovljena HUD lista Sus Chunks**: temna steklena kartica z akcentno črto, števcem najdb, vrsticami s pestro % značko, smerjo+razdaljo in tanko vrstico napredka v barvi odstotka; pill nad hotbarom ima barvni rob in akcent;
  - nastavitve: Scan Radius (10 ch), Min Percent (35 %), Only Below Ground (privzeto izklopljeno), Show Boxes / Info Card / Pill.
  - **Permanent peak memory (novo, kot Kuro/Glazed „Sus Chunk Finder“):** za vsak chunk (po strežniku in dimenziji) se trajno hrani **najvišji odstotek, kar ga je chunk kdaj dosegel**, z razčlenitvijo točk, Y razponom in časom — v `config/nova/sus_chunks.json`. Kasnejši slabši scan (re-mask, megla, drug način) vrednosti **ne zniža in je ne izbriše**; preživi unload chunkov, relog in restart igre. Tako najdbe iz spusta pod Y 0 / relog metode ostanejo prikazane tudi po vrnitvi na površje. Ukaza `/nova sus` (seznam najbližjih shranjenih najdb) in `/nova sus clear` (brisanje shranjenih najdb na tem strežniku).
  - **Razširjene površinske sledi:** poleg obstoječih kategorij scanner prepozna še cobblestone / cobbled deepslate (sledovi kopanja), obsidian, lestve, scaffolding, chains, iron bars, znake, bannere, postelje, delovne postaje (crafting table, smithing table, loom, stonecutter, grindstone, cartography table, fletching table, lectern, composter, cauldron, crafter) ter poljščine/farme (farmland, wheat, carrots, potatoes, beetroots, sugar cane, nether wart, sweet berries, hay, stebla melon/pumpkin, cocoa …).
  - Naravne strukture, ki povzročajo lažne zadetke (ametistove geode, bambus, kelp, sweet berries, sugar cane, magma, crying obsidian, copper/tuff trial chamberji, deepslate bricks ancient city, nether bricks, prismarine, purpur, mossy ...), so izključene iz štetja.
  - **Neprekinjeno osveževanje**: vsak chunk v radiju se znova analizira vsakih ~5 s (in takoj ob premiku/teleportu/preklopu dimenzije), tako da scanner takoj opazi bloke, ki jih strežnik pošlje šele kasneje (npr. ko DonutSMP anti-ESP odmaskira chunk). Najdbe se hranijo kot trajni vrhunci (peak memory) in se ne brišejo samodejno.
  - **Vidni BaseHunter zaznamki (zmanjšan UI)**: BaseHunter baze se izrišejo kot modri 3D okviri chunkov z **zelo majhno** kartico (`BASE 17`, smer+razdalja, X/Z), **majhnim** pillom `BASE 17  8m S` nad hotbarom, majhno puščico na robu zaslona (kadar je najbližja najdba izven pogleda) in kompaktnim čipom na vrhu, ko gledaš bazo. HUD *Base Radar* je skrajšan na eno vrstico (`BASE 39  8m S`). Če je modul vklopljen v profilu, se HUD pripomočka *Base Radar* in *Sus Chunks* samodejno vklopita ob zagonu.
- **Chunk Loader (BETA, neaktivno - oznaka BETA v GUI)**: celoten opis spodaj je arhivski; modul je trenutno onemogocen (ne posilja laznega Y, ne blokira chunk paketov). DonutSMP anti-ESP na paketnem nivoju skrije bloke pod igralcem (nadomesti jih s kamenjem/deepslate/zrakom), dokler strežnik misli, da si nad tlemi; šele ko strežnikov Y pade pod ~0, se chunki okoli tebe odmaskirajo in pošljejo prave bloke. Chunk Loader prepiše odhodne movement pakete (`LocalPlayer.sendPosition` mixin) tako, da strežniku pošilja postopoma padajoč lažni Y (korak ≤ 9 blokov/tick, da vanilla „moved too quickly“ sprejme verigo; privzeto do **Y −51**), medtem ko klient vizualno ostane tam, kjer si. Ko lažni Y doseže cilj, strežnik odmaskira chunke pod tvojim pravim X/Z, BaseHunter in Sus Chunks pa se takoj znova zaženeta (Trigger Rescan) in najdeta prave bloke. Ob izklopu se lažni Y gladko povzpne nazaj na pravega; ob server setbacku/teleportu (`ClientPacketListener.handleMovePlayer` mixin) se spust ponovno sinhronizira. Deluje v pulzih: po doseženem Spoof Y ostane `Hold Ticks` (privzeto 80 tickov = 4 s), nato se povzpne nazaj, počaka `Pause Ticks` (40 tickov) in ponovi — tako lahko med letenjem osvežuješ odmaskiranje, ne da bi predolgo visel pod tlemi. `Abort on Damage` (privzeto vklopljeno) takoj prekine spust, če med spoofanjem izgubiš health (npr. dušenje v blokih na lažnem Y). `Keep Unmasked` (privzeto vklopljeno) zavrne poznejše anti-ESP re-mask chunk pakete (`ClientboundLevelChunkWithLightPacket` mixin) za chunke, ki so že dali pravo najdbo, da pravi bloki ostanejo na klientu. **Setbacki in kick „Teleport ignored":** DonutSMP anti-cheat (Vulcan) na lažni Y odgovarja s popravki pozicije (setback). Če klient teh teleportov ne upošteva (stara možnost *Ignore Setbacks*), DonutSMP igralca **kicka z „Teleport ignored"**. Zato je privzeta nastavitev `Cancel Teleports` **IZKLOPLJENA**: teleporti gredo skozi vanilla handler (brez kicka), vsak setback med spoofanjem pa prekine trenutni pulz in takoj začne nov spust z nove realne pozicije (z `Fall Boost`). Če anti-cheat zaporedoma zavrne 8 pulzov, se spoof **samodejno ustavi** (sporočilo v chatu) — tako zaščitiš račun pred kickom/banom. `Gravity Fall` (privzeto vklopljeno): spust po vanilla fiziki padanja (`v = (v + 0.08) · 0.98`, končna hitrost ~3,92 b/t) namesto stalnih 8 b/t. `Fall Boost` (privzeto 1,6 b/t): začetna hitrost padanja na začetku pulza (vanilla začne z 0) — višja vrednost pomeni hitrejši spust do Spoof Y. `Cancel Teleports` (eksperimentalno, privzeto izklopljeno): ob setbacku pošlje vanilla-style potrditev (`AcceptTeleportation` + echo `PosRot` na cilj teleporta, da strežnik teleport šteje za sprejet), klient ostane na svoji pravi poziciji, spoof veriga pa se nadaljuje od Y-ja teleporta — poskus bypassa brez rubber-banda (na DonutSMP še vedno možen kick „Teleport ignored"). **Legit pot:** ko je modul vklopljen, `Keep Unmasked` in scanner delujeta tudi brez spoofa — pojdi pod Y 0 (jama / skopaj se) in odmaskirani chunki se ohranijo tudi po vrnitvi na površje. Nastavitve: Spoof Y, Step, Hold Ticks, Pause Ticks, Cancel Teleports, Gravity Fall, Only on DonutSMP, Trigger Rescan, Keep Unmasked, Abort on Damage, Chat Feedback. **Opozorilo:** spreminjanje strežnikovega Y brez pravega gibanja je točno tisto, kar preverjajo movement anti-cheati (Vulcan) — bypass je eksperimentalen in ga uporabljaš na lastno odgovornost.
- **DonutSMP Mode**: z enim klikom vklopi BaseHunter, FPS Boost, Sprint + Donut Region in Base Radar HUD (Sus Chunks je BETA in se ne vklopi).

### Prestige-inspired moduli (novo, originalna koda Nove)
Po primerjavi s Prestige Client (119 modulov) smo dodali 10 modulov, ki pokrivajo njegove base-hunt in uporabne PvP/utility funkcije, plus lastne **Netherite Finder** (ancient debris v Netherju), **Nova Sounds** (originalna glasba + zvocni efekti), **Nova Pause** (custom Esc meni s Spotify kartico) ter **Spawner / Portal / Stash Finder** - skupaj **33 modulov** (od tega 3 BETA, neaktivni: Sus Chunks, Chunk Loader in Trajectories):
- **Storage ESP** (Base Finding): izriše glowing 3D okvire okoli shramb, ki jih strežnik res pošlje — chesti, trapped chesti, ender chesti, barreli, shulker boxi, hopperji, dispenserji, dropperji, peči in brewing standi. Barve po tipu, oznake z imenom in razdaljo, opcijski tracers; range 128 m, max 120 boxov. Anti-ESP na DonutSMP skrije podzemne shrambe, dokler nisi pod Y 0 oz. chunk ni odmaskiran (poveži s Chunk Loader *Keep Unmasked*).
- **Block ESP** (Base Finding): scanner po chunk sekcijah za spawnerje / trial spawnerje / vault, ametist (budding + clusterji), portale, ancient debris, utility bloke (enchanting table, beacon, lodestone, respawn anchor, conduit) in opcijsko valuable ores (samo tisto, kar strežnik res pošlje). Obsidian in crying obsidian se namenoma **ne** zaznavata (preveč zadetkov). Grupe vklopov, Min/Max Y, range 96 m, max 100 boxov, labels/tracers.
- **Item ESP** (Base Finding): glowing boxi + lebdeče oznake (`64x Diamond`) za padle iteme skozi stene, barva po rarity (common/uncommon/rare/epic), opcijsko *Only Valuable*, range 64 m, max 48.
- **Netherite Finder** (Base Finding, samo Nether): označi chunk sekcije (16×16×16), kjer je **skrit ancient debris**. Ob vsakem prejetem chunk paketu prebere surove sekcijske palette (block states + biomes) in preveri, ali paleta vsebuje `ancient_debris`, medtem ko ga podatki uporabijo **0-krat** — to je uhajanje palete pri anti-XRay (strežnik zamenja skrite bloke z netherrackom, a v paleti pogosto pusti originalni state). Take sekcije označi **zlato** (`Ancient Debris?  chunk X, Z  Y 16-31`); sekcije, kjer je ancient debris res poslan (uporabljen > 0), označi **zeleno** (`Ancient Debris`). Deluje samo v Netherju (tudi custom Nether dimenzijah, npr. DonutSMP `smp_nether`). Nastavitve: Range (256 m), Max Render (64), Labels, Tracers, Show Hidden, Show Confirmed. Modul bere samo novo prispele chunk pakete — vklopi ga, nato se premakni / relogaj (ali F3+A), da zajameš že naložene chunke; najdbe veljajo za trenutno sejo (do izklopa/ponovnega zagona).
- **Player ESP** (Render): boxi okoli drugih igralcev skozi stene, barva glede na health, oznaka `ime 18.5 HP` + razdalja, opcijski tracers, *Ignore Invisible*.
- **Trajectories [BETA - inactive]** (Render): pearl throw je odstranjen; modul je na seznamu z oznako BETA, vendar se ne more vklopiti in ne izrisuje nobene napovedi leta ali pristanka.
- **Auto Totem** (Combat): drži Totem of Undying v offhandu — totem iz hotbara zamenja z enim SWAP klikom, iz glavnega inventarja s tremi PICKUP kliki (en klik na tick, random zamiki 160–360 ms). *Trigger Health* (20 = vedno), *Hotbar First*; deluje z zaprtim inventarjem (container 0).
- **Auto Armor** (Misc): primerja armor v inventarju z nošenim (armor points + 0.5×toughness, bonus za enchant in durability) in obleče najboljšega za vsak slot (helmet/chest/legs/boots) prek 3-klik sekvence; *Keep Elytra* privzeto vklopljen, da ne zamenja elytre med letenjem.
- **Fast Place** (Misc): skrajša vanilla right-click cooldown (4 ticke) med držanjem desnega gumba; *Min Speed* / *Max Speed* (0–4 ticke, random po postavitvi), *Blocks Only* (privzeto vklopljeno). Mixin `MinecraftUseDelayMixin` na `Minecraft.handleKeybinds`.
- **Fast EXP** (Misc): *Manual* — hitrejše metanje XP stekleničk med držanjem desnega gumba; *Automatic* — ko je oprema z Mending poškodovana, izbere XP stekleničko iz hotbara, jo meče z random zamikom in po popravilu vrne prejšnji slot.
- **Auto Tool** (Misc): med kopanjem bloka izbere najboljše orodje v hotbaru (najprej tisto, ki lahko izkoplje blok, nato najvišja mining speed) z random zamikom.
- **Česa namenoma nismo dodali:** *XRay* in *Ore Simulation* (Prestige uporablja seed sveta; DonutSMP seed skrije in premakne koordinate, zato tam ne delujeta — nadomestita jih Block ESP / Storage ESP), ter blatant cheat moduli (Kill Aura, Reach, Velocity, Backtrack, Silent Aim, Hitboxes, Criticals, Fast Bridge, Fake Lag ...), ki bi na DonutSMP skoraj zagotovo prinesli ban. Prav tako nimamo ločenih modulov za stvari, ki jih Nova že pokriva: *Free Look* = Free Look, *Sprint* = Sprint, *Auto Clicker* = Auto Clicker, *Aim Assist* = Aim Assist, *Triggerbot* = Trigger Bot, *Auto Crystal / Obby Crystal* = Crystal Aura, *Anchor Macro/Placer/Exploder/…* = Anchor Aura, *Render Optimizer / Full Bright* = FPS Boost + Fullbright, *Ambience / Weather* = Visuals skybox/weather teme.

### Nova Sounds (Misc, novo) — lastna glasba in zvočni efekti
Vsa glasba in zvočni efekti so **originalno sintetizirani za Novo** (numpy sinteza → OGG Vorbis, brez tujih avtorskih del) in so v `assets/nova/sounds/` z definicijami v `assets/nova/sounds.json`; registrirani so kot `nova:menu_music`, `nova:ui_open`, `nova:ui_close`, `nova:ui_click`, `nova:toggle_on`, `nova:toggle_off`, `nova:notify`, `nova:found`.
- **Menu Music** (`menu_music.ogg`, 57 s loop, 84 BPM ambient/electronic skladba „Nova Horizon“): predvaja se kot looping glasba na glavnem meniju (Nova Home / TitleScreen in ostalih menijih, dokler ni naložen svet), samodejno utiša vanilla menu glasbo, ob vstopu v svet/strežnik se ustavi in ob vrnitvi v meni spet začne. Uporablja Minecraft *Music* volume slider × *Music Volume* modula.
- **UI zvočni efekti** (če je *UI Sounds* vklopljen): odpiranje ClickGUI (`ui_open`), zapiranje (`ui_close`), klik v GUI (`ui_click`), vklop/izklop modula (`toggle_on`/`toggle_off` — tudi prek keybinda), obvestilo Staff Detector (`notify`) in najdba baze / skritega ancient debris (`found`, z 2,5 s cooldownom).
- Nastavitve modula: **Menu Music** (privzeto vklopljeno), **Music Volume** (55 %), **UI Sounds** (privzeto vklopljeno), **SFX Volume** (70 %).
- `Nova Sounds` je v tvojem profilu že vklopljen; modul teče tudi na meniju (NovaClient tick), zato glasba slišiš takoj ob zagonu igre.

### Nova Pause + Spotify (Misc, novo)
Ko je modul **Nova Pause** vklopljen, **Esc v igri** (in vsak klic vanilla `Gui.setPauseScreen`, npr. izguba fokusa) odpre custom **Nova Pause** zaslon namesto vanilla menija (mixin `GuiPauseScreenMixin`). Zaslon je narejen po vzoru sleek dashboard menija (prilagojen 1280×720 virtualni mreži, samodejno skaliran):
- **Leva kolona kartice** (vsako lahko izklopiš v nastavitvah modula):
  - **Spotify card** — album art, naslov, izvajalec · Spotify, velik play/pause gumb, prejšnja/next pesem, čas in klikabilen progress bar (seek). Če Spotify desktop ni odprt, prikaže „Open Spotify to connect“; klik na play odpre Spotify in poskusi vzpostaviti sejo.
  - **Scene check** — dimenzija, biom in chunk/koordinate; klik odpre Base Finding stran v ClickGUI.
  - **Performance** — FPS, ms/frame in RAM % (real-time).
  - **Clock & Weather** — lokalni čas, datum in vremenska ikona (sonce/luna/dež glede na uro in vreme v svetu).
  - **User card** — tvoja skin glava (2D obraz iz skin teksture), ime in „You“; klik odpre Player stran v ClickGUI.
- **Sredina**: tvoj 3D player model (enak render kot v inventarju) in imenski pill z imenom + „You“. Med odprtim Nova Pause so vanilla HUD (hotbar, srčki, chat) in roka prve osebe skriti (`HudPauseHideMixin`, `HandPauseHideMixin`), da je svet za menijem čist; ob zaprtju se samodejno vrnejo.
- **Desna kolona**: oznaka MULTIPLAYER/SINGLEPLAYER, ime strežnika/sveta, „N online • P ms“, status (Not paused / Paused), velik **Back to Game** gumb, **Options** (vanilla options), **Advancements**, **Statistics**, **Mods** (Nova Mods + Modrinth brskalnik), **More** (razširi: Nova ClickGUI, Social Interactions), in **Disconnect** / **Save & Quit to Title** (rdeč gumb). Esc zapre menu in vrne v igro.
- **Spotify povezava (Windows)**: brez logina, API ključev ali Premiuma — uporablja **Windows SMTC** (System Media Transport Controls) prek priloženega PowerShell mostu `assets/nova/scripts/spotify_bridge.ps1` (ob zagonu se skopira v `config/nova/spotify_bridge.ps1`). Most teče kot **trajen proces** (JSON vrstice prek stdin/stdout): stanje/položaj se osvežuje vsakih ~0,45 s, ukazi play/pause/next/prev/seek pa se izvedejo v ~10–30 ms, s takojšnjo optimisticno posodobitvijo gumbov v UI (brez občutnega zamika). Bere pesem/izvajalca/status/položaj iz **Spotify desktop aplikacije** in pošilja ukaze neposredno v Spotify; ko meni ni odprt, se most po ~12 s samodejno ustavi. Album art se asinhrono poišče prek javnega Deezer search API-ja, zaobljeni vogali pa se izrežejo pred nalaganjem v teksturo. Deluje samo na Windows z odprtim Spotify desktopom.
- Nastavitve modula **Nova Pause**: Spotify Card, Scene Card, Performance Card, Clock Card, User Card, Player Model (vse privzeto vklopljene). V tvojem profilu je modul že vklopljen.

### Free Look (Player)
Drži tipko (**privzeto V**, spremenljivo v nastavitvah modula) in premikaj miško — kamera se obrne, telo in smer gibanja pa ostaneta nespremenjena. Ob spustitvi se pogled gladko vrne na igralčev pravi pogled. Deluje prek mixinov `EntityTurnMixin` (miškin premik se ne prenese na igralca) in `CameraFreeLookMixin` (zamik samo na kameri); nastavitvi *Key* in *Sensitivity*.

### Crystal Aura & Anchor Aura (Combat)
- **Crystal Aura**: samodejno postavlja End Crystale na obsidian/bedrock blizu tarče in jih takoj zatem udari (eksplodira). Deluje prek običajnih interakcij igralca (`gameMode.useItemOn` / `gameMode.attack`) — brez posegov v odjemalčevo gibanje. Nastavitve: Target Range, Place Range, Break Range (do roba hitboxa), Place/Break Delay, Self Safe Distance, Rotate, Swap Back.
- **Anchor Aura**: postavi Respawn Anchor blizu tarče, ga napolni z glowstoneom (4 naboje) in aktivira, da eksplodira (samo v Overwordu/Endu; v Netherju se modul ustavi). Nastavitve: Target/Place/Action Range, Place/Action Delay, Self Safe Distance, Auto Place, Rotate, Swap Back.
- Oba modula izbereta tarčo enkrat na akcijo (brez skakanja med tarčami), preverita vidnost (line of sight) in doseg, pri vklopljenem **Bypass** pa ciljata gladko in delujeta šele, ko je križec dovolj blizu.

### Staff Detector + Staff Online HUD (Player)
- **Staff Detector** na DonutSMP poišče, kdo od osebja je online: pregleda **tab listo** (rank oznake v prikaznem imenu in team prefix/suffix: `[MOD]`, `Admin`, `SrMod`, `Helper`, `Owner`, `Manager`, `Developer`, `Support`, `Builder`, `Trial`, `Watchdog` ...) ter **header/footer tab liste** (npr. `Staff Online: Alex, Steve` ali `[MOD] Alex`). Barvne kode so odstranjene, ujemanje je samo kot celotna beseda (da navadna imena ne sprožijo lažnih zadetkov).
- Ko se osebje prijavi/odide, sproži toast + sporočilo v chat (*Chat Alerts*). Deluje samo na strežnikih z `donutsmp` v naslovu (*Only on DonutSMP*, privzeto vklopljeno).
- **Staff Online HUD** (samodejno se vklopi z modulom; premakneš ga v HUD editorju) kaže seznam `STAFF ONLINE (n)` z imeni; ko modul ni aktiven oz. čaka na DonutSMP, izpiše stanje.
- Ukaz `/nova staff` izpiše trenutno zaznano osebje.

### Trigger Bot (legit / sloppy, prenovljeno)
Trigger Bot je prenovljen tako, da ne deluje več robotsko in ne sega prek vanilla dosega:
- **Vanilla doseg**: napad je dovoljen samo, če je razdalja od oči do hitboxa znotraj `Max Reach` (privzeto 2,85; trdo omejeno na vanilla `entityInteractionRange()` − 0,05 ≈ 2,95). Stara različica je napadala do 6 blokov → takojšnja reach zastavica.
- **Sveža preveritev križca ob napadu**: pred vsakim udarcem se znova preveri trenutni pogled (`getViewVector` → `AABB.clip` na rahlo povečan hitbox), ne le `crosshairPickEntity` iz prejšnjega frejma.
- **Človeški odzivni čas**: `Min Reaction` 160 ms / `Max Reaction` 340 ms z težkim repom (nekatere reakcije so opazno počasnejše) in redkimi motnjami (+120–570 ms).
- **Sloppiness** (privzeto 65 %): verjetnost obotavljanja/izpuščenega klik okna, naključni prag polnjenja napada na udarec (`Cooldown` 94 % ± `Cooldown Jitter` 8 %) in dodatni zamiki, da udarci ne padejo vedno na isti tick.
- Ne napada med uporabo predmeta (jedenje, lok, ščit) in upošteva Staff Guard iz Bypassa.

### Slow Hand (Render)
Ko udariš ali kopaš, se roka/orožje v prvi osebi premika **počasneje** — samo vizualna animacija zamaha (mixin v `LivingEntity.updateSwingTime`, kjer se `swingTime`/`attackAnim` lokalnega igralca premikata z nastavljeno hitrostjo). Hitrost napada, rudarjenje in paketi ostanejo nespremenjeni. Nastavitev **Speed** (5–100 %, privzeto **20 %** = 5× počasneje; 100 % = vanilla).

### Bypass (humanizacija combat modulov)
Modul **Bypass** (Misc) poskrbi, da so Combat moduli videti bolj človeški; samodejno se vklopi ob vklopu Crystal Aura / Anchor Aura (in takrat vklopi tudi Staff Detector):
- **Smooth Aim** (Aim Speed, Aim Tolerance): namesto trenutnega snap obrata se pogled obrača postopoma (največ N °/tick), akcija pa se izvede šele, ko je križec znotraj tolerance.
- **Humanize**: koraki rotacije so kvantizirani na mrežo občutljivosti miške (GCD), s spremenljivo hitrostjo in rahlim jitterjem; rotacijski paket se pošlje enkrat na tick (brez podvojenih paketov).
- **Timing Jitter**: naključna variacija zamikov akcij/klikov + občasni mikro premori (Crystal/Anchor Aura, Trigger Bot, Auto Clicker).
- **Safe Reach**: postavljanje do 4,5 bloka od oči, udarci po kristalu do 3,6 bloka od roba hitboxa; preverjanje vidnosti prek `clip`.
- **Slot Delay**: hotbar slot se zamenja vsaj en tick pred uporabo in vrne šele po akciji (brez menjave naprej-nazaj v istem ticku).
- **Staff Guard** (Staff Radius): če je zaznano osebje v radiju, se avtomatika začasno ustavi.
- Modul lahko kadar koli izklopiš in moduli se vrnejo na osnovno (bolj očitno) delovanje.

> Nobena odjemalska nastavitev ne more *zagotoviti* bypassa anti-cheata — humanizacija zmanjša le najbolj očitne vzorce paketov. Uporabljaj v skladu s pravili strežnika in na lastno odgovornost.

### Mod installer (Modrinth brskalnik)
V ClickGUI → **Mods** sta dva zavihka:
- **Curated**: 9 kuriranih FPS modov, gumbi **Install / Remove / Install All / Refresh**, async prenos z Modrintha + SHA-1, status/napake.
- **Modrinth** (novo): iskalnik vseh Fabric modov za Minecraft 26.2. Vpiši ime in pritisni **Enter** (ali klikni **Search**); prazen query oziroma gumb **Top Mods** naloži najbolj priljubljene modove. Rezultati (ime, opis, avtor, število prenosov) se nalagajo prek Modrinth search API-ja s filtrom `project_type:mod` + `categories:fabric` + `versions:26.2` + client-side. **Install** prenese izbrani mod in vse obvezne odvisnosti (`required` dependencies) v mods mapo, z izbiro najnovejše release različice za 26.2, SHA-1 preverjanjem in branjem `fabric.mod.json`; **Remove** izbriše jar. Nameščeni modi se prepoznajo po mod id-ju, preslikava Modrinth projekt → mod id se shrani v `config/nova/modrinth_projects.json`. **Load more** naloži naslednjih 12 zadetkov.
- V dev okolju `run/mods`, v pravi igri pa mods mapa aktivnega Fabric 26.2 profila; po namestitvi/odstranitvi je potreben restart igre.

---

## Zagon

### 1) Dev zagon (offline dev racun)
```powershell
.\gradlew.bat runClient
# ali dvoklikni start.bat
```
- OpenGL backend (`--graphicsBackend opengl`) + G1GC; ob zagonu se prenesejo FPS moduli v `run/mods`.
- **Multiplayer v dev okolju:** `runClient` uporablja **offline dev racun** brez Mojang seje. Povezava na strežnik sicer steče, a online-mode strežniki (DonutSMP, mcpvp ...) prijavo zavrnejo z `Failed to log in: Invalid session`. To je omejitev dev okolja, ne clienta — preverjeno z `gradlew runClient -PnovaMpTest` (log: `MpTest: result screen=DisconnectedScreen`).

### 2) Multiplayer s svojim racunom (uradni launcher)
1. V uradnem launcherju uporabi Fabric profil **`fabric-loader-26.2`** (Nova zahteva Fabric Loader `>=0.19.0`; launcher samodejno ustvari profil z najnovejšim stabilnim loaderjem, npr. `0.20.1`, ali ohrani obstoječi `0.19.5`).
2. V profilu (`.minecraft\installations\fabric-loader-26.2\mods`) in `.minecraft\mods` morajo biti: `nova-client-0.1.0-alpha.jar`, `fabric-api-0.161.2+26.2.jar` in FPS moduli. Če želiš osvežiti/ponovno namestiti:
   ```powershell
   .\gradlew.bat installClient
   # ali dvoklikni install.bat, ali v Nova Launcherju klikni Install / Update all
   ```
   Ukaz samodejno odstrani starejše `fabric-api-*.jar` (da ni konflikta) in skopira vse potrebno. Nova Launcher od zdaj naprej namesti mod-e neposredno (brez Gradla): Fabric profil + Fabric API + 9 performance modov z SHA-1 preverjanjem.
3. Zaženi Fabric profil za 26.2 in se prijavi z Microsoft racunom — DonutSMP in ostali online strežniki delujejo.

### 3) Prenosni paket za prijatelja (vse samodejno)
Prijatelju ni treba ničesar ročno nameščati (ne Java, ne Gradle, ne Fabric installer). Dvoklikni **`make-friend.bat`** (ali poženi `make-friend.ps1`), ki zgradi mapo **`dist\NovaClient\`** in **`dist\NovaClient-Friend.zip`** (~50 MB):
- `Start Nova.bat` — zažene launcher s priloženim Java 25 runtime (`runtime\`, narejen z `jlink`), zato deluje tudi na računalniku brez Jave;
- `NovaLauncher.jar` + `nova-client-0.1.0-alpha.jar`;
- `README.txt` s kratkimi navodili.

Ob prvem zagonu launcher **samodejno** (brez klika na Install):
1. ustvari Fabric profil `fabric-loader-26.2` (Fabric Meta → najnovejši stabilni loader za MC 26.2, npr. 0.20.1) in po potrebi prenese vanilla `26.2` metadata JSON;
2. namesti `nova-client-0.1.0-alpha.jar` v profil in `.minecraft\mods`;
3. prenese Fabric API 0.161.2 in 9 kuriranih performance modov z Modrintha (SHA-1 preverjanje, predpomnilnik `.minecraft\.nova-cache`);
4. ustvari začetni performance preset (`config\nova\profiles\default.json`: FPS Boost, Sprint, Fullbright, Nova Sounds, Nova Pause) — obstoječih configov ne prepiše;
5. gumb **Launch** nato odpre uradni Minecraft Launcher, izbere `fabric-loader-26.2` in sam pritisne PLAY. Prijatelj potrebuje le Windows 10/11 x64, uradni Minecraft Launcher in Microsoft racun z kupljenim Minecraft: Java Edition (ob prvem zagonu se enkrat prijavi; igra in Java runtime za MC se preneseta prek uradnega launcherja).
- Varnost: launcher zavrne namestitev, če zazna delujoč Minecraft proces (da ne pokvari jarov); obstoječih tujih modov v `.minecraft\mods` ne briše.

> Upoštevaj pravila strežnikov. Modul **Bypass** humanizira delovanje Combat modulov (gladko ciljanje, človeški zamiki, varne razdalje), a ne garantira, da te anti-cheat ne bo zaznal — uporaba je na lastno odgovornost.

---

## Custom Multiplayer & Singleplayer UI (novo)
Vanilla seznama streznikov in svetov sta zamenjana z lastnima Nova zaslonoma (isti stil kot Nova Home / Pause, 1280x720 virtualno platno, gladke pisave, animirani hover in scroll):
- **Multiplayer (`NovaMultiplayerScreen`)**: kartice streznikov z favicon ikono, imenom, IP-jem, verzijo, **zivim pingom (ms)**, stevilom igralcev in MOTD-jem (barvne kode so pociscene); gumbi **Play / Edit / Delete** na vsaki kartici, **Direct Connect**, **+ Add Server**, iskalnik, `Up/Down` izbira, `Enter` join, `F5` osvezi ping, `Esc` nazaj; lastni modalni dialogi za dodajanje/urejanje/brisanje/direct connect (validacija, Enter = potrdi, Esc = zapri).
- **Singleplayer (`NovaSingleplayerScreen`)**: kartice svetov s pravo ikono sveta, imenom, ID-jem mape, verzijo, casom zadnjega igranja ter oznakami (Survival/Creative ..., Hardcore, Cheats, Experimental, Locked/Incompatible/Needs conversion); gumbi **Play / Edit / Delete**, **+ Create New World**, **Refresh**, iskalnik, `Up/Down`, `Enter`, `F5`, `Esc`; potrditev brisanja v lastnem modalu, urejanje odpre EditWorldScreen, ustvarjanje CreateWorldScreen.
- **Samodejna zamenjava (`JoinMultiplayerScreenMixin`, `SelectWorldScreenMixin`)**: vsak vanilla prehod na JoinMultiplayerScreen ali SelectWorldScreen (npr. SafetyScreen, drugi modi, tipkovnica) se samodejno preusmeri na Nova zaslona, z ohranjenim nadrejenim zaslonom za nazaj.

---

## Nova Launcher (namizna aplikacija)
Pravi mali launcher v stilu Prestige/Kuro launcherja (Java Swing, lastno risan UI, brez zunanjih knjižnic) — **`Nova Launcher.lnk`** (bližnjica v mapi projekta in na namizju) ali **`NovaLauncher.bat`**.

- **Home:** hero s predogledom tvojega ClickGUI-ja, gumb **Launch** (samodejni setup: Fabric 26.2 profil + Nova jar + Fabric API + 9 performance modov neposredno prek Modrintha/Fabric Meta, brez Gradla — nato **samodejno v ozadju** odpre uradni Minecraft Launcher, izbere profil Fabric 26.2 (ob hladnem zagonu v `launcher_profiles.json` posodobi `lastUsed`, da je profil prvi/izbran) in **sam klikne zeleni PLAY**; dovolj je torej en klik na **Launch** v Nova Launcherju. Klik gre prek `PostMessage` na Chromium render widget launcherja, zato ne krade fokusa; gumb PLAY se prepozna po barvi/obliki iz posnetka okna (`PrintWindow`), profil pa prek dropdowna. Gumb **Official Launcher** odpre launcher brez samodejnega Play), izbirnik **MINECRAFT VERSION** (◀ ▶) z vsemi profili iz `launcher_profiles.json` in nameščenimi verzijami iz `.minecraft\versions` (npr. Fabric 0.20.1 · Minecraft 26.2 „Nova ready“, Fabric 1.21.11, 26.4.1, 1.8.9 ...; izbira se shrani), kartica **Supported Versions** s preklopoma *Client / Performance* in hitre bližnjice (Mods folder, Screenshots, Config, Launcher/Project) ter namigi za tipke. Dev/offline `runClient` ni več privzeti način zagona.
- **Mods:** 9 kuriranih modov + Nova Client + Fabric API s statusom *Installed / Missing* (bere `fabric.mod.json` iz profilnih mod map in `.minecraft\mods`), gumb **Install / Update all** (požene neposredni auto-setup), hitri dostop do mape mods.
- **Settings:** štiri stikalne nastavitve (samodejna namestitev Fabric 26.2 + performance modov, **Auto-press Play in the official launcher** — samodejni Play, minimiziranje ob zagonu, prikaz poteka v statusni vrstici — shranjene v `launcher.properties` v mapi launcherja), pregled poti z gumbi *Open* in kartica About s stanjem Fabric profila in Nova jar-a. Pomožna skripta `launcher\resources\autoplay.ps1` (Win32 `PostMessage`/`PrintWindow`) je vgrajena v `NovaLauncher.jar` in se ob zagonu izvleče v `%TEMP%\nova-launcher\autoplay.ps1`.
- Statusna vrstica sproti kaže potek (spinner + vrstica auto-setup izhoda) in rezultat. Ob prvem zagonu (manjka profil ali mod) se auto-setup sproži samodejno takoj ob odprtju okna.
- Ponovni build launcherja: `launcher\build.bat` (ustvari `launcher\NovaLauncher.jar`); prenosni paket za prijatelja: `make-friend.bat`; diagnostični posnetki brez prikaza okna: `java -Dnova.shot.dir=... -jar launcher\NovaLauncher.jar`.

---

## Kontrole in ukazi
| Kaj | Tipka / ukaz |
|---|---|
| ClickGUI | desni **Shift** |
| HUD Editor | levi **Alt** |
| Free Look (drži) | **V** (spremenljivo v modulu Free Look) |
| Zapri GUI | **Esc** ali desni Shift |
| Filter All / Enabled, list / grid | klik na chip oz. ikono v vrstici pod naslovom |
| Velikost UI (70–150 %) | Settings → Interface → UI Scale (`-` / `+`, klik na % = 100 %) |
| Vizualne teme (skybox, Home, loading) | ClickGUI → **Visuals** (kartice + možnosti); na Home kartici ◀ ▶ |
| Nova Home → Singleplayer | **Enter** ali gumb Singleplayer |
| Modul razširi / skrij nastavitve | klik na kartico (če ima nastavitve) |
| Modul vklopi / izklopi | toggle na kartici (ali desni klik na kartico) |
| Slider reset | desni klik na slider |
| Enum prejšnja/next | desni/levi klik na chip |
| Keybind | klik na chip → pritisni tipko (Esc prekliče, Delete/Backspace pobriše) |
| `/nova` | odpri ClickGUI |
| `/nova hud`, `/nova mods`, `/nova toggle <ime>`, `/nova list`, `/nova donut` | ostalo |
| `/nova bases`, `/nova bases clear` | BaseHunter seznam / brisanje |
| `/nova sus`, `/nova sus clear` | Sus Chunks shranjene najdbe (peak memory) / brisanje na tem strežniku |
| `/nova staff` | izpiše trenutno zaznano osebje (Staff Detector) |

---

## Gradle ukazi
| Ukaz | Opis |
|---|---|
| `gradlew runClient` | dev client (prenese FPS module v `run/mods`) |
| `gradlew runClient -PnovaSelftest` | samodejni vizualni + funkcijski test: posname vse strani (list/grid, teme, Visuals, Base Finding ...), HUD, toast-e, HUD editor, **Nova Home**, **Loading overlay**, preveri zvoke (`sounds` + `sfx play`), posname **Modrinth brskalnik** (`nova_gui_mods_modrinth.png`), nato v svetu preizkusi BaseHunter, preveri BETA neaktivnost (Sus Chunks, Chunk Loader, Trajectories / pearl throw), **Storage/Block/Item ESP**, **Auto Armor + Auto Totem**, **Modrinth install/remove (Iris)**, **Nova Pause (Esc pot prek `pauseGame` + Spotify kartica)** ter **dnevni/nočni skybox in neurje** (`run/screenshots/nova_home.png`, `nova_loading.png`, `nova_gui_visuals*.png`, `nova_gui_mods_modrinth.png`, `nova_world_esp.png`, `nova_world_pause.png`, `nova_world_sky_night.png`, `nova_world_sky_day.png`, `nova_world_sky_storm.png`, log `SelfTest finished`) |
| `gradlew runClient -PnovaMpTest` | preizkus povezave na `play.donutsmp.net` (v dev okolju pričakovano `Invalid session`; posnetka `nova_mp_*.png`) |
| `gradlew build` | zgradi `build\libs\nova-client-0.1.0-alpha.jar` (projekt je v `D:\NovaClient`, izven OneDrive) |
| `gradlew downloadPerfMods` / `installPerfMods` | prenos oz. namestitev FPS modulov |
| `gradlew installClient` | Nova + Fabric API + FPS moduli v `.minecraft/mods` + Fabric 26.2 profil |
| `make-friend.bat` | prenosni paket `dist\NovaClient\` + `dist\NovaClient-Friend.zip` (z Javo 25 runtime in samodejno namestitvijo Fabric + modov) |

---

## Konfiguracija
- `config/nova/config.json` — aktivni profil, notifikacije, menu blur
- `config/nova/profiles/<ime>.json` — tema, moduli, HUD pozicije
- `config/nova/bases.json` — BaseHunter zaznane baze
- dev: `run/config/nova/`, prava igra: `.minecraft/config/nova/`.

## Pisave in licence
- **Nunito** (SIL OFL 1.1) — `assets/nova/fonts/OFL-Nunito.txt`
- **Crimson Text** (SIL OFL 1.1) — `assets/nova/fonts/OFL-CrimsonText.txt`
- Pisave se uporabljajo samo kot vnaprej izrisani bitmap atlasi; izvorni TTF-ji so v `research/fonts/`.
- Ikone, 9-slice oblike in senca so originalne (generirane v `gen_icons.py` / `gen_ui_assets.py`).

## Struktura
```
src/main/java/dev/nova/client/
  NovaClient.java          vstopna točka, tipke, ukazi
  SelfTest.java            avtomatski vizualni/funkcijski test (-Dnova.selftest=true)
  MpTest.java              preizkus multiplayer povezave (-Dnova.mptest=true)
  config/ConfigManager     profili in shranjevanje
  hud/                     HUD manager + elementi (Watermark, ArrayList, Info, Donut Region, Base Radar, Sus Chunks, Staff Online)
  mixin/                   Fullbright, Free Look (EntityTurn + CameraFreeLook), LocalPlayerAccessor, PlayerTabOverlayAccessor,
                           SkyRendererMixin + FogRendererMixin (skybox, skrije vanilla sonce/luno), WeatherEffectRendererMixin (dež nevihte),
                           TitleScreenMixin (Nova Home), LevelLoadingScreenMixin + ConnectScreenMixin (loading overlay),
                           LivingEntitySwingMixin (Slow Hand)
  mods/ModInstaller        Modrinth installer
  module/                  moduli (16): combat (Auto Clicker, Trigger Bot, Aim Assist, Crystal/Anchor Aura), movement (Sprint),
                           render (Fullbright, Zoom, Slow Hand), misc (FPS Boost, DonutSMP Mode, Bypass),
                           player (Free Look, Staff Detector), Base Finding (BaseHunter, Sus Chunks, Chunk Loader), DonutSMP Mode
  render/                  Render2D (AA 9-slice, shadow, gradient, teksture, pisave), NovaSkyRenderer (skybox kupola)
  ui/                      ClickGuiScreen, NovaHomeScreen, NovaLoadingOverlay, HudEditorScreen, SusChunkOverlay, Icons, Fonts, NovaFont, NotificationManager, Ui, theme/
  visual/                  VisualTheme, NovaVisuals (8 vizualnih tem: skybox dan/noč, Home & loading ozadja, megla)
  world/                   BaseStore, DonutRegions, SusChunk, SusChunkStore
src/main/resources/assets/nova/   curated_mods.json, icon.png, lang/, fonts/, textures/gui/ (visuals/, loading_emblem, loading_ring, icons),
                           textures/environment/sky/ (16 skybox tekstur: <tema>_day.png / _night.png)
research/                  raziskava Kuro/Prestige + pisave (ni del jara)
docs/PLAN.md               načrt razvoja
```
