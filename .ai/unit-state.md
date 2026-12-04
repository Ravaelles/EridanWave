# Stan jednostki zamiast ifów: AdvanceGate i Close poza fazą walki (living doc)

Status: WDROŻONE 2026-12-04 (P0-P3, 4 commity: f89ac6e77, 0f7447ae8, 7188e1941, 813cb88d4;
baza 1813 + StarEngine doctrine green, jar w slocie). Ten plik to doktryna
+ luki + stan drzewa na świeży start.

## Doktryna właściciela (słowo w słowo, do trzymania się)

Jednostka ma STAN: ucieka (fleeing), atakuje (attacking), maszeruje
(advancing) - i to stan decyduje, KTÓRE fazy w ogóle mogą się wykonać.
AdvanceGate to forma marszu do przodu: maszerowanie MUSI ustąpić
atakowaniu i kajtowaniu. Jeżeli wróg jest w zasięgu, AdvanceGate nie
powinien się wykonywać W OGÓLE - nie ze względu na jakiegoś ifa
wewnątrz, tylko dlatego, że nie jesteśmy w fazie marszu.
To samo Close: kiedy powinniśmy atakować albo kitować, Close nie
powinien przejmować klatki - ma niższy priorytet, wręcz nie powinien
startować w tej fazie.

## Obserwowane incydenty (słowa właściciela)

1. Sekwencja `30-Engage, 30-StandAndFire, 30-Close, 31-KiteAway`
   i NIE PADŁ STRZAŁ. Powinniśmy albo atakować, albo robić kite away -
   a wykonał się Close (i StandAndFire bez strzału).
2. Od pierwszych klatek (0-30) konflikt AdvanceGate vs ForceAttack:
   dwie klasy non-stop się nadpisują (rozkaz marszu vs rozkaz ataku).

## Wdrożenie (fakir z kodu i gier, nie plan)

FOLLOW-UP N1-N4 (commit b6b89ccb0; baza 1820):
- N1 strand: march backstop (`UnitState.backstopMarch`: Closing + unclaimed
  + brak kontaktu; tripwire `MarchBackstop` - far-strand nie wrócił) +
  `forcesDuelWindow` pokrywa contact-band przy wetowanym Close (kernel
  red-first w EngageAdvanceSuite; DL-statua f349 i ZDL-statua zamknięte).
- N1 młyn: `HuntBehavior.roamHeld` (jeden latch-holder, PerGame-reset;
  zwalnia tylko lokalny kontakt) + `roamHeld=false` default w
  `shouldHunt/shouldSearch` (red-first; reszta call-site'ów bit-identyczna)
  + wpięcie w HuntStage i obie ścieżki WalkStage. Walk/Search 826x martwy,
  RoamHold jeden flip na kadłub.
- N2: cień rozdzielony (agree po claimowanych + unclaimed-per-state +
  cross-family tripwire; live 100% agree, zero cross-family).
- N3: cross-pin DuelOrder<->UnitState (red-check flipem).
- N4: ForceAttack watch (98-221x na swarmach; 0x na 1v1-sliverach - nisza
  udokumentowana) + sonda `marginBlocksLoaded` w snapshocie (1 blok/1v1,
  zero na swarmach - margines zostaje).

P0 (f89ac6e77, zero behavior): `UnitState.stateFor/family/stateOfPhase`
+ `OrderShadow.tallyState/stateSummary` + EndOfGame. Kernel pinowany
red-first (UnitStateSuite), cień mierzy wyłącznie.

P1 (0f7447ae8): `FightDispatcher.groupsFor` (red-first suite) - pre-gates
+ tylko rodzina stanu, `hintStart` usunięty (dead). Brak claimu w rodzinie
= `UnitHold` probe (change-only, bez rozkazu - act() zanieczyściłby
FlapLedger). Walk-technique exemption (Dodge+March) nietknięty.

P2 (7188e1941): `ForcedAttackDuelStage` ostatnia w fazie Close (gate
`claimsForcedApproach` red-first + vintage `combat.forcedDuel/forcedVictim`
pisany raz w `FightSnapshot.read`, czytany przez stan/nogę/marsz-brace;
`braceLatch` dzielony). `forcedDuel` (okno 2.0-2.5, zdrowe działo, bez
one-touch, poza contact-duel) zamyka zamiast dressować; `drillStandsDown`
(formForced) demotuje Kite (stary fallback werdyktu, nazwany z przodu);
`ForceAttack` dopuszczony w `FormationPack` (drillująca linia strzela
zamiast stać - inaczej noga w fazie Close nie sięga ramy wetowanej przez
skład). Contact-abstain `UnitHold` w ogonie engage. Semantyka Close:
nigdy nie preemptuje Shoot/Kite (pin w FightFlowOrderSuite) + cooling/
worth/shells/retreat veta nietknięte.

P3 (813cb88d4): `OrderShadow.tallyBe/beSummary` (jedna linia w
`Action.act`, tylko leaf-claimy `Be*`; EndOfGame) + jeden vintage
`combat.foeNearContact` (snapshot pisze, March i ForcedAttack czytają).
Retirement legacy `Be*`: brak gier z unikalnymi claimami (1v1: zero,
ZDL: tylko BeDetector-observer) - miernik czeka na batch.

A/B (jar z drzewa): 1v1 4-0 (V530-563, hity 4-6 vs baseline 6-14,
kill-time równy, first volley f83-143 vs f32 - kontakt nondonowany)
+ ZDL 1-1 (V32/3 f926 SZYBCIEJ niż baseline V1190/V959; D26/4 f4820).
DŁUG: młyn ZDL-g2 (Walk/Search 59x + Hold<>AttackMove 275x od f730)
to tekstura zaparkowanej dziury mop-up/closure na migoczącym latchu
(Walk-roam vs Hunt-roam) - baseline 2-0 bo hint Move omijał Search
i Walk-roam szedł steady. Następny unit: własność blind-młyna
(state-latch? unifikacja roamów? - najpierw vintage migotania).

## Analiza mechanizmu (potwierdzone czytaniem kodu, nie domysły)

Dispatch to `FightFlow.order` (FightFlow.scala:28-63, fazy w kolejności:
Dodge, CrucialShoot, Retreat, Shoot, Search, Kite, Dress, Close,
March), "first claim wins", ALE start spaceru to nie zawsze początek:
`FightDispatcher` (linia 48) bierze pre-gates + `dropWhile(start)` od
przewidzianej fazy. Przewidywanie (`FightPhaseKernel.phaseFor`,
KOLEJNOŚĆ MA ZNACZENIE):

1. `marchOwnsFeet` -> March (hint Move -> start od Dress!)
2. `loadedShot` -> Shoot
3. `searchWanted` -> Search (hint Engage -> start od Search!)
4. `kiteWanted` -> Kite
5. `dressHolds` -> Dress (hint Move -> start od Dress!)
6. `closeCalled` -> Close (hint Engage -> start od Search!)
7. fallback -> March (hint Move -> start od Dress!)

`hintStart` (FightPhaseKernel.scala:37-42):
Engage -> Search, Kite -> Kite, Move -> Dress, reszta -> Shoot.

Wniosek strukturalny (jądro skargi): hint Move pomija fazy Shoot
(Volley!), Search i Kite - spacer zaczyna się od Dress, więc ani
salwa, ani kite nie mogą się wykonać w tej klatce, choćby werdykt
krzyczał. Hint Engage pomija tylko Shoot (Kite dalej jedzie).
Żaden if wewnątrz AdvanceGate/Close tego nie naprawi, bo problem
nie jest w bramce nogi tylko w tym, że dobra faza w ogóle nie
startowała:

- Drill-held (marchOwnsFeet) sprawdza się PRZED loadedShot: hull
  z naładowanym działem i nacierającym wrogiem idzie hintem Move,
  Volley nigdy nie strzela, Kite nigdy nie kituje - marsz owns
  the frame. To jest podejrzany nr 1 dla "nie oddaliśmy strzału".
- closeCalled daje hint Engage (Close/AdvanceGate przejmują klatkę,
  ale Kite dalej jedzie - pominięty jest tylko Volley), dressHolds
  daje hint Move (pomija też Kite i Search).
- Weto "duel owns contact" (EngageAdvance.duelOwnsContact, A/B 1v1
  3-0) dotyczy TYLKO March: forceAttack + drillOrChase stand down
  w zasięgu+2. NIE dotyczy: (a) hintów które pomijają Shoot/Kite
  (tam Volley/Kite w ogóle nie startuje - weto nie ma czego
  chronić); (b) rallyOutlier/braceUnderThreat (osobne nogi w tym
  samym stage'u - celowo nietknięte); (c) fallthrough po Decline:
  jak duel abstainuje a marsz stoi, nikt nie przejmuje - Charge
  albo nic (stanie w kontakcie).

## Uczciwe zastrzeżenia (sprawdzić PRZED kodem, na focus-logu)

1. f30 StandAndFire-bez-strzału + f31 KiteAway to DOKŁADNIE poprawny
   przebieg dla chłodzącej armaty (hold, potem kite). Jeżeli działo
   było zimne, to NIE jest bug - to doktryna. Bugiem jest tylko
   wtedy, gdy działo było NAŁADOWANE. Do potwierdzenia na focus-logu:
   Volley-akt w okolicy + brak VolleyWaste/dead-foe = salwa nie padła
   mimo gotowości (pełny cd czyta tylko TEMP sonda - patrz NOGI).
2. Flap AdvanceGate/ForceAttack w otwarciu (wróg daleko, >range+2):
   weto go NIE dotyczy z definicji (liczy kontakt). Jeżeli to TEN
   flap właściciel widzi, potrzebna jest histereza na forced window
   (engage/release), nie szersze weto. Do potwierdzenia: czy
   nadpisywanie trwa PO wejściu w kontakt, czy tylko w marszu
   otwarcia (tam duel legalnie abstainuje - ktoś musi iść).
3. Rally/brace w kontakcie: celowo poza wetem. Jeżeli live pokaże
   ICH flap z duelem, rozszerzyć weto - nie zgadywać.

## Kierunek strukturalny (wdrożony 2026-12-04 - to już nie projekt)

Jeden stan jednostki na klatkę (`UnitState.stateFor` nad `FightSnapshot`),
dispatcher puszcza TYLKO rodzinę faz stanu (`groupsFor` + pre-gates),
rozłączność przez konstrukcję:

- Fleeing: Dodge + CrucialShoot + Retreat (żadnych plantów/holdów ataku).
- Fighting: CrucialShoot + Shoot (Volley) + Close-duel (w tym ForceAttack
  jako ostatnia noga), BEZ March i BEZ Dress.
- Kiting: tylko Kite (loaded plantuje przez HoldVolley).
- Closing: Search (Hunt) + Close (w tym ForceAttack) - zamykanie i duchy.
- Advancing: Dress + March, kontakt-duel gasi marsz (vintage, nie if).
- Idle: sam March (brak rozkazów, nogi do nikogo).

Rozstrzygnięte danymi: Close to faza FIGHT (po Shoot i Kite, pin
kolejności); ForceAttack to noga Close (nie marszu); jawny HOLD to
probe-only (bez rozkazu); drill stand-down i forced window liczy stan,
nie fallback.

## Stan drzewa (fakty, nie plany)

WPIĘTE i zielone (baza 1820, StarEngine 2081 green, jar w slocie):
- Smycz (ZealotLeashStage) jako ostatnia-przed-Brawl noga fazy Close
  (P1 wylaczyl Dress w duelach i smycz nie wracala zilotow - ZDZD 0-4;
  po przenosinach 1-1 z mechanizmem).
- isAllowedToVolley: jedno miejsce na pozwolenie salwy (Volley,
  loadedShot, Abuse, charge). One-touch veto w środku.
- Search tylko po niewidzialnym na UMS (mop-up nie wchodzi w walkę).
- Duel-owns-contact: forceAttack + drillOrChase stand down w
  zasięgu+2 (TYLKO March; hint-skip, rally, brace i fallthrough
  nietknięte - patrz luki powyżej).
- HUD: rozkaz na szaro na górze, 8 ostatnich zachowań z klatkami,
  najnowsze na żółto. Focus-log per UMS mecz (.ai/behavior-log.md).
WYCOFANE (A/B pokazało koszt, brak zysku): late-volley veto,
  scratched-vs-slowlot veto (9/2.6), approach lead 3.0, detour 3x.
  Wszystkie z red-first suitami; odtworzenie = jeden commit.
OTWARTE: margines slowlot (wpięty, A/B mieszane 3-1/0-kill wipe
  + 2-hit win - werdykt zależy od NÓG, patrz niżej), nogi
  (zamrożony gap mimo Kite - następny unit: TEMP sonda gap/cd/
  heading-lock/walidacja/abort na 1v1 do pierwszego wipe'u/grindu,
  potem fix otwierania; BEZ tego każde czekanie ryzykuje pacyfizm).
