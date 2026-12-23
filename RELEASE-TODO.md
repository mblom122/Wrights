# Wrights før neste hovedversjon

Kode, tester og dokumentasjon er oppdatert lokalt på `wright-models-and-hangar-rework` med utgangspunkt i `eddc32f`. Versjonsnummeret står på `0.3.1`. JAR-filen er et lokalt testbygg. Endringene er ikke publisert.

## Fortsett her

1. Kjør `git status --short` og `git diff`. Husk nye filer som Git ennå ikke sporer, særlig `JobGhosts.java`, testene og `src/main/resources/data/wrights/structure/test_empty.nbt`.
2. Bruk prosjektets nåværende fem dronenivåer og modulære modeller. De tidlige Apex-utkastene beskriver en eldre implementasjon.
3. Prioriter spilltestene under. Bruk en egen instans og en kopi av en eldre verden. Ingen av de automatiske testene bruker spillerens egne verdener.

## Kontrollert lokalt med Java 21, Minecraft 1.21.1 og NeoForge 21.1.265

Kjør kommandoene fra prosjektroten med `.\gradlew.bat --offline` foran. Utelat `--offline` dersom avhengighetene ikke er lastet ned ennå.

| Oppgave | Siste resultat |
| --- | --- |
| `build --rerun-tasks --warning-mode all` | 191 av 191 JUnit-tester besto. 107 tester før gjennomgangen. |
| `runGameTestServer -PwrightsMinimal --no-configuration-cache` | 13 av 13 besto med Curios og ingen valgfrie integrasjoner. |
| `runGameTestServer --no-configuration-cache` | 13 av 13 besto med blant annet AE2, GuideME, Jade, JEI, Mekanism og Framed Blocks. |
| `runGameTestServer -PwrightsRefinedStorage --no-configuration-cache` | 13 av 13 besto med både AE2 19.2.18 og Refined Storage 2.0.9. |
| `git diff --check` og kontroll av JAR-filen | Ingen feil i diffen. 166 JSON-filer uten doble nøkler, 32 dronemodeller og 49 droneteksturer. Teststruktur, servertester, skjermbildeverktøy og Blockbench-prosjekter er utelatt. |

De samme 13 servertestene kjøres i tre miljøer. Testen for digital lagring bruker de moddene som finnes i hvert miljø. Loggene ligger i `%LOCALAPPDATA%\Wrights\build\gametest-*\logs\latest.log`. Gradle sjekker at den aktuelle testserveren faktisk rapporterer gjennomførte tester. GitHub Actions er satt opp til å bygge og kjøre minste og største oppsett. Den eksterne jobben er ennå ikke kjørt.

## Viktigste rettinger og dekning

- [x] **Server og klient**  Dedikert server starter uten klientkonfigurasjon. Klienten rydder opp etter frakobling og oppdaterer hologrammer per blokk og dimensjon.
- [x] **Bygging og materialer**  Avbrutt blokkbytte beholder originalen og tilbakefører reserverte materialer og energi. Hvis spilleren har fått utbyttet i Survival, må originalblokken være tilgjengelig for å angre. Den kan etterfylles og handlingen prøves på nytt.
- [x] **Lager**  Testet innskudd, uttak, navn, delvis leveranse og kobling til manglende dimensjon mot faktiske AE2- og RS-nettverk i testverdenen. Rettet opptelling av rotorer og tilbakeføring ved mislykket uttak.
- [x] **Lagring og energi**  Begge porthalvdelene, kabellading, store energiverdier, forskning med full kø, blandede chassis og eldre dronedata har regresjonstester. Det delte tegningsbiblioteket er testet med skadet fil og opptatt skrivelås.
- [x] **Modeller**  Lest inn alle eksporterte deler og testet teksturer, animasjonsdata og posisjoner. Modellen kan liste en undergruppe før forelderen. Sirkulære referanser avvises ved innlasting.
- [x] **Guider**  Oppdatert README, ENERGY, installasjonsveiledning, endringslogg, engelsk hjelp og verktøytips. Testene sjekker 24 hjelpesider, forskningsnavn og beskrivelser, oppskrifter, delmodeller og utvalgte standardkostnader. En separat kontroll fant ingen manglende nøkler eller feil antall plassholdere blant 923 direkte tekstnøkler.
- [x] **Pakking**  `isolatedPack` kopierer bare JAR-filen fra det aktuelle bygget. Kontroller likevel at målinstansen bare har én versjon av Wrights før oppstart.

## Manuell kontroll før publisering

- [ ] Åpne en kopi av en verden fra forrige utgave. Last inn gamle droner, delvis utstyrte chassis og lagrede tegninger. Start serveren på nytt midt i et byggeoppdrag, etter energioverføring og med full forskningskø. Sammenlign inventar, energi, fremdrift og droner før og etter.
- [ ] Prøv den pakkede JAR-filen i en ren klient og på en separat server. Kontroller alle fem nivåene, blandede deler, port, hologrammer, rotorer, kjernelys og Apex-stråle ved bæring. Bytt dimensjon og server. Test også Create og Copycats+ der de er aktuelle.
- [ ] Kjør med to spillere. Prøv automatisk produksjon, full ryggsekk, nettverksbrudd og frakobling under levering. Sjekk at én spillers avbrudd ikke påvirker den andre. Tell gjenstander før og etter, også navngitte deler og blokker med egne innstillinger.
- [ ] Prøv Exchange i Survival med Void av og på, blokk med annet utbytte enn seg selv og et område beskyttet av en annen mod. Prøv å angre før og etter etterfylling.
- [ ] Les hjelpesider, knappeetiketter og verktøytips i selve klienten ved liten og stor grensesnittskala. Kontroller linjebrudd, dynamiske verdier og opplåsingskrav. Teksttestene dekker struktur og utvalgt innhold, ikke en visuell gjennomgang av alle 2 191 strengene.
- [ ] Gjennomgå de tre gjenværende Java-varslene ved neste NeoForge-oppgradering. `Mirror` og `BlueprintTransforms` bruker `rotate(Rotation)` uten en spillverden. Den nyere varianten krever verden og posisjon.
- [ ] Velg versjonsnummer, flytt `Unreleased` i endringsloggen og bygg på nytt. Kontroller innholdet i den endelige filen og gjennomgå alle nye og endrede filer før publisering.
