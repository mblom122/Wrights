# Wrights før neste hovedversjon

Første runde ligger på GitHub som [c096ad6](https://github.com/mblom122/Wrights/commit/c096ad635e57a4d942e8cde47ef94216126b5523) på grenen `wright-models-and-hangar-rework`. GitHub Actions besto for den committen. Senere endringer, inkludert servergjennomgangen, er testet lokalt og ligger i arbeidsmappen. Versjonsnummeret står på `0.3.1`. Ingen ny versjon er publisert.

## Fortsett her

1. Kjør `git status --short` og `git diff`. Husk nye filer som Git ennå ikke sporer, blant annet `SERVER.md`, `WrightsGameTestsServer.java`, `GhostBatch.java`, `GhostBatchTest.java` og `ShapeProgressTest.java`.
2. Bruk prosjektets nåværende fem dronenivåer og modulære modeller. De tidlige Apex-utkastene beskriver en eldre implementasjon.
3. Prioriter spilltestene under. Bruk en egen instans og en kopi av en eldre verden. Ingen av de automatiske testene bruker spillerens egne verdener.

## Kontrollert lokalt med Java 21, Minecraft 1.21.1 og NeoForge 21.1.265

Kjør kommandoene fra prosjektroten med `.\gradlew.bat --offline` foran. Utelat `--offline` dersom avhengighetene ikke er lastet ned ennå.

| Oppgave | Siste resultat |
| --- | --- |
| `serverBundle --rerun-tasks --warning-mode all` | 404 av 404 JUnit-tester besto. Ingen hoppet over. |
| `runGameTestServer -PwrightsMinimal --no-configuration-cache` | 74 av 74 besto med Curios og ingen valgfrie integrasjoner. |
| `runGameTestServer --no-configuration-cache` | 74 av 74 besto med blant annet AE2, GuideME, Jade, JEI, Mekanism og Framed Blocks. |
| `runGameTestServer -PwrightsRefinedStorage --no-configuration-cache` | 74 av 74 besto med både AE2 19.2.18 og Refined Storage 2.0.9. |
| `git diff --check` og kontroll av JAR-filen | Ingen feil i diffen. 208 JSON-filer uten doble nøkler, 40 dronemodeller og 58 droneteksturer. Teststruktur, servertester, skjermbildeverktøy og Blockbench-prosjekter er utelatt. |

De samme 74 servertestene besto i alle tre miljøer og på nytt etter omstart. Ingen `ERROR` eller `FATAL` i serverloggene. Første oppstart oppdaterte testkonfigurasjonen. Eldre profiler fikk standardverdier for manglende Age- og Assembler-innstillinger. Sammenligning med sikkerhetskopiene viste at eksisterende verdier var beholdt. Advarslene som gjensto ved omstart gjaldt Curios-refmapper, Minecraft-kommandoer og ressursstier i utviklingsmiljøet.

Testen for digital lagring bruker de moddene som finnes i hvert miljø. Loggene ligger i `%LOCALAPPDATA%\Wrights\build\gametest-*\logs\latest.log`. Gradle sjekker at den aktuelle testserveren faktisk rapporterer gjennomførte tester. GitHub Actions er satt opp til å bygge og kjøre minste og største oppsett.

## Viktigste rettinger og dekning

- [x] **Server og klient**  Dedikert server starter uten klientkonfigurasjon. Klienten rydder opp etter frakobling og oppdaterer hologrammer per blokk og dimensjon.
- [x] **Bygging og materialer**  Avbrutt blokkbytte beholder originalen og tilbakefører reserverte materialer og energi. Hvis spilleren har fått utbyttet i Survival, må originalblokken være tilgjengelig for å angre. Den kan etterfylles og handlingen prøves på nytt.
- [x] **Lager**  Testet innskudd, uttak, navn, delvis leveranse og kobling til manglende dimensjon mot faktiske AE2- og RS-nettverk i testverdenen. Rettet opptelling av rotorer og tilbakeføring ved mislykket uttak.
- [x] **Lagring og energi**  Begge porthalvdelene, kabellading, store energiverdier, forskning med full kø, blandede chassis og eldre dronedata har regresjonstester. Det delte tegningsbiblioteket er testet med skadet fil og opptatt skrivelås.
- [x] **Modeller**  Lest inn alle eksporterte deler og testet teksturer, animasjonsdata og posisjoner. Modellen kan liste en undergruppe før forelderen. Sirkulære referanser avvises ved innlasting.
- [x] **Guider**  Oppdatert README, ENERGY, installasjonsveiledning, endringslogg, engelsk hjelp og verktøytips. Testene sjekker 24 hjelpesider, forskningsnavn og beskrivelser, oppskrifter, delmodeller og utvalgte standardkostnader. En separat kontroll fant ingen manglende nøkler eller feil antall plassholdere blant 878 direkte tekstnøkler i den siste kontrollen, inkludert nummererte plassholdere.
- [x] **Pakking**  `isolatedPack` kopierer bare JAR-filen fra det aktuelle bygget. Kontroller likevel at målinstansen bare har én versjon av Wrights før oppstart.

## Andre runde etter c096ad6

- [x] Køen beholder innsendingsrekkefølgen per spiller etter lagring og innlasting. En påbegynt Shape-jobb husker hvilke celler dronene ble ferdige med, også når de ble tatt i ulik rekkefølge. Eldre lagringer kan vise mindre fremdrift mens ukjente celler undersøkes på nytt.
- [x] Historikken frigir dronene. Angre og gjenta tildeler ledige droner på nytt i Survival. Servertesten for Angre laster inn jobben og bruker en annen drone fra en plassert port.
- [x] En avvist gruveblokk blir ikke forsøkt brutt igjen etter innlasting. Liming over en lik tønne beholder innholdet. Hvis én tilbakeføring kaster et unntak, forsøkes de øvrige fremdeles.
- [x] AE2 og Refined Storage teller hele varelisten i én gjennomgang. Testet blandede og navngitte droner, delvis uttak og manglende oppskrift. Leveringen husker opprinnelig hangar, lagertilkobling og eksakt variant. Full produksjon med aktive maskiner gjenstår som spilltest.
- [x] Global tar vare på tegninger med utilgjengelige blokker og skjuler dem til en kompatibel modpakke åpner dem. Testet med simulert blokkregister. Egen lokal kopi beholdes hvis lagringen mislykkes. Uavhengige endringer flettes. Hvis to instanser endrer samme tegning, vinner siste lagring.
- [x] Hologrammer deler grensen per bilde og prioriterer de nærmeste blokkene. Testet utvalgsalgoritmen. Den faktiske visningen må sjekkes i klienten.

## Servergjennomgang

- [x] **Porter og droner**  Søket sjekker blokkenheter i lastede chunks og beholder tidligere rekkevidde. Testet eierskap, alternativ port ved full hangar, gjenoppretting med frakoblet eier og like koordinater i ulike dimensjoner. Portlysene deler en oversikt over opptatte droner per tick.
- [x] **Jobber og økter**  Serveren velger aktive jobber for påloggede eiere. Innlogging synkroniserer køen. Frakobling frigjør hangarlåser og uferdige bestillingsplaner. Aksepterte bestillinger blir liggende.
- [x] **Tegninger**  To simulerte spillere redigerte samme tegning. Første lagring overlevde den andres lagringsforsøk. Avbryt gjenopprettet ikke en slettet tegning. Dette gjelder samme serverprosess. Global kan slås av under `[features]`.
- [x] **Nettverk**  Testet grense på null og én blokk, langt dimensjonsnavn, stor hologrammelding under 1 MiB og lange historikktekster med Unicode.
- [x] **Drift**  Se [serverguiden](SERVER.md). Standardfilen på testserveren er `config/wrights-server.toml`. En eksisterende fil under `<verden>/serverconfig/` med samme navn overstyrer standardfilen. `serverBundle` lager `distributions/wrights-0.3.1-server.zip` under byggemappen med kun veiledningen og én Wrights-JAR. Curios må installeres separat. Unngå å kopiere hele `modpack/mods`, som har gamle bygg.
- [ ] **Belastning**  Mål ticktid, minne og lagring i den faktiske modpakken med flere samtidige klienter og store jobber. De automatiske testene bruker isolerte utviklingsservere. Verdiene i serverguiden er forslag til utprøving.

## Manuell kontroll før publisering

- [ ] Bestill droner til to hangarer. Bytt lagertilkobling mens AE2 beregner en plan, og igjen etter at produksjonen har startet. Sjekk at knappen ikke bestiller samme jobb to ganger og at ingen levering tar en annen navngitt drone.
- [ ] Vis flere byggejobber og en nærmere forhåndsvisning samtidig. Test `ghostBudget=0`, stor Shape etterfulgt av Bridge eller Stairs, og materialrekkefølge på en rotert form med hull. Random viser et eksempel før serveren velger frø.
- [ ] Åpne Global med to modpakker i et isolert bibliotek. Sjekk at en skjult tegning kommer tilbake med alle blokker og innstillinger når riktig pakke åpner den.

- [ ] Åpne en kopi av en verden fra forrige utgave. Last inn gamle droner, delvis utstyrte chassis og lagrede tegninger. Start serveren på nytt midt i et byggeoppdrag, etter energioverføring og med full forskningskø. Sammenlign inventar, energi, fremdrift og droner før og etter.
- [ ] Prøv den pakkede JAR-filen i en ren klient og på en separat server. Kontroller alle fem nivåene, blandede deler, port, hologrammer, rotorer, kjernelys og Apex-stråle ved bæring. Bytt dimensjon og server. Test også Create og Copycats+ der de er aktuelle.
- [ ] Kjør med to spillere. Prøv automatisk produksjon, full ryggsekk, nettverksbrudd og frakobling under levering. Sjekk at én spillers avbrudd ikke påvirker den andre. Tell gjenstander før og etter, også navngitte deler og blokker med egne innstillinger.
- [ ] Prøv Exchange i Survival med Void av og på, blokk med annet utbytte enn seg selv og et område beskyttet av en annen mod. Prøv å angre før og etter etterfylling.
- [ ] Les hjelpesider, knappeetiketter og verktøytips i selve klienten ved liten og stor grensesnittskala. Kontroller linjebrudd, dynamiske verdier og opplåsingskrav. Teksttestene dekker struktur og utvalgt innhold, ikke en visuell gjennomgang av alle 2 300 strengene.
- [ ] Gjennomgå de tre gjenværende Java-varslene ved neste NeoForge-oppgradering. `Mirror` og `BlueprintTransforms` bruker `rotate(Rotation)` uten en spillverden. Den nyere varianten krever verden og posisjon.
- [ ] Velg versjonsnummer, flytt `Unreleased` i endringsloggen og bygg på nytt. Kontroller innholdet i den endelige filen og gjennomgå alle nye og endrede filer før publisering.
