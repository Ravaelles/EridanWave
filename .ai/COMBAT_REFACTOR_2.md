# COMBAT_REFACTOR_2 — jeden rozkaz, jeden decider, zero zbędnych wykonań

Kontynuacja `COMBAT_REFACTOR.md` (tamten plik NIE jest w całości DONE — zostaje).
Powód nowego pliku: stara mapa opisuje fazy i nogi; ten plik opisuje chorobę
poprzeczną: **N deciderów na 1 pytanie + duplikację rozkazów** (te same
`Commander.move/attack/hold`, te same `toAttack`, te same skany co ramkę).

Zasady (ostrzejsze niż w części 1 — najważniejszy system, bez pośpiechu):

- 1 pytanie = 1 kernel (czyste liczby, suite) + 1 bus (pamięć, per frame) + nogi read-only.
- Nogi wykonują, nigdy nie decydują. Drugi decider merguje się DO holdera, nigdy obok.
- Każdy IF w kodzie produkcyjnym ma odpowiednik w teście; nie milion testów —
  wiele asercji w jednym teście, wiersz na wiersz tabeli.
- Zmiana zachowania tylko: czerwony test → kod → zielony base + StarEngine →
  `./build-jar.sh` → `ums-batch.sh` z mechanizmem w logach (akty, nie W-L).
- Trace strings (`act`, `probe`) bez zmian bez rozkazu właściciela.
- Najpierw pomiar (ledger), potem kasowanie. Najpierw duplikat rozkazu, potem logika.

## 1. Inwentaryzacja: N deciderów na 1 pytanie bojowe

### Q1. Walczyć czy uciekać (vote)
- `Skirmish/FightOrFlee.scala:29,38,50,53,159` — jedyny writer `decideFight`, ale wejścia z `FightFacts` + posture + sim.
- `Skirmish/FightRules.scala:82,91,99,127,137,148,157,167` — kernel first-match-wins (cannotFight → willToFight → outmatched → contactState → cloak → noAmmo → objectives).
- `Skirmish/NoRetreat.scala:27,31,46,59,69,84,100,110,132,173` — rejestr nigdy-nie-uciekaj (suicide, dragoonBrave/Pack, reaverBrave, homeStand, tanksAtNatural, retreatForbidden latch, proxyDefense memo, umsEndgame).
- Nadpisywacze `shouldFight` spoza vote: `BeZealotVsZealot`, `BeRushingZealot (ZealotRushAssessment)`, `BeMutalisk`, `GetRepairedMobile`, `Actions/Cast`, `CombatManeuvers.dodge → decideFight(false)`, `walk → fightReason=Walking`.
- `Decisions/RetreatVerdict.scala:57,118,151,165` — `shouldHold` + `update` (2 writerów: `MarchOrders:342` + `CombatTechniques:127`) + `held/heldArmy` (24f) + `suppressUmsOpening` (<240f) + `lonely` (12T).
- `Decisions/RetreatAllowed.scala:38,49` — `forCluster (score<180 || hardCounter, armed≤12T, !proxy)` / `forUnit (hp≤35 || cluster)`.
- `Decisions/RetreatExtraPenalties.scala:29,68,95` — `penalizedScore (<12 wojów i ≥45T od mainu → ×0.75)`, floor 48f, mnożnik 0.6–1.0.
- `Decisions/ClusterPosture.scala:31,46,76` — `advances = Fight||HoldLine`, `overrulesRetreat (skim≥150)`, `next` (startWithdraw<0.35/stop>0.65, coverage≥0.5, fight≥1.5 z histerezą 0.2, minWithdraw 48f). Writer: `SquadAttack.updatePosture:348`.
- `Decisions/NaturalChokeRetreat.scala:21,32`, `Decisions/RetreatForbidden.scala:28,53`, `Battles/ArmyStrength.scala:24` (global <130 routuje, <140 na jednostkach, UMS 70).
- Czytelnicy: `MotionVerdict.desired`, oba `verdictRetreat`, `FightFlow.read.retreatOrdered`, `umsDuelist`, `SquadState.allows`.

### Q2. Czy duel może iść (advance) — 3 wyliczenia
- `Combat/CombatTechniques.scala:183-239` → `technique` (Flee/Fallback/Fight/Walk + `TankVerdict.Leave → Fallback`).
- `Combat/Combat.scala:543` (`dispatchByTechnique`) — posture + heldArmy + overruled + umsDuelist + `!farWait && !assembly && MotionVerdict != Dress`.
- `Combat/CombatEngagement.scala:616` (`engage`) — posture/suicide/yolo + `!marchHome` lub `EngageAdvance.posturelessAdvance` + umsDuelist; potem `outerGate` (`:271`: reach/noVolley/exempt/chase/loneBlade + arrival/outlier/forced/screened) i `kiteGate/tradeWorth/Close` (`:338,363,437`).
- `Decisioning/FightFlow.scala:141,166,240` — `phaseFor` (March→Dodge→March(feet)→CrucialShoot→Retreat→Shoot→Search→Kite→Dress→Close→March), `read` (buduje snapshot), `dispatch` (tabela `order`). `hintStart` (`:225`) tnie tabelę od hinta.

### Q3. Kto rusza nogami
- `Decisions/MotionVerdict.scala:79,92,108,127` — `desired (Withdraw>Duel>Dress>Advance)`, upgrade ostro / downgrade po 3f, tick tylko `MarchOrders:416`, czytają: engage, dispatchByTechnique, `FightFlow.read`, Hunt, EngageAdvance.
- `combat.shouldRetreat = techniqueIs(Fallback,Flee,Excuse)` (`Combat.scala:372`).
- `squadIntent.marchHome/safety`, `Commander.move/hold/forceTo`, `CombatManeuvers.*`.

### Q4. Fallback / dress / hold linii — 10+ nóg na 1 pytanie
- `Behaviors/ApproachEnemyFormation.scala:125 vanguardVerdict / 180 adjustLine` — Pending + mate≥2 + tracked foe w 20T + `!outranges+standsWinning(1.5x)` + `!shouldPushThrough(10T,12T)` + `shouldYield(own,avg,0.2T)` → krok do `avg-tol`.
- `Behaviors/ApproachEnemyFormation.scala:265 metronom/farStride, 280 slot-walk (2.0T), 295 stallNudge (4f), 300 explicitHold`, `390 dressLatch (12/15T + 1.5T), 418 packFightLatch (2.0/3.5T), 392 farFromPack (6T packBand)`.
- `Behaviors/ZealotLeashBehavior.scala:30` — 5.5/3.8/0.5 + veto działa 8T + TankHug; konflikt: `ZealotsBehindGoonsBehavior:39` (ten sam zealot, inne pytanie: dystans vs hydry).
- `Behaviors/ZealotsBehindGoonsBehavior.scala:39` — dragoony>0 + hydry + pressFree (2.5T) + `!bladeMajority(0.7)` + `!outmatches(2x,12T)` + `!shouldPushThrough(10T)` → hold 2.0T za foremost goonem.
- `Behaviors/ClusterRejoinBehavior.scala:28` — 14T / 8T z ofiarą; konflikt: `MarchOrders:563 rally (4T+0.5) / 621 outlier / 643 join (0.6T) / Gates:34 CatchUp (6/4T)`.
- `MarchOrders:653 dressLeg` (`shouldHoldForPack`: consensus, enemy≤20T, `!static≤8T`, `!massed(6 w 4T)`, holdDress 2.5/1.5T, `!targetsInRange`, `!threatInReach≤2T`), `:155 farWaitHolding / :179 farCreep (0.2T/24f) / :516 farWait`, `:538 umsHoldLeg`, `:284 assembleFor / :195 assemblyHolding / :202 isDrilling`, `:267 dragoonScreenHolds`, `:236 outlierStandsDown`, `:739 getTravel`.
- Pure: `MarchDress (holdDress 2.5/1.5, outlier, holdForPack, farWait 5/6T, shouldPushThrough 10T + odds≥100 + okno 12T)`, `SlotDiscipline (maySlot: !fire + damage≥60f + !verdict; mayDress + budynek≤8T + melee≤4T)`, `SquadRally (rally 4T+0.5, join 0.6T)`, `CatchUpMarch (6/4T)`, `MotionVerdict`, `ClusterCohesion (8/14T)`.
- Czołgi/statyki/linia: `TankVerdict.desire (dead-zone, hug, 2.0/1.5, pack 12T, escort 14T)`, `TankHold`, `TankHug (sieged≤7T, cd≥5f)`, `StaticStandoff (7.8/9.1/6.6/15.2 + wound 2.7T + nudge 0.05T)`, `ArtilleryKeepOff (13.1+2.0T, release 1T)`, `FormationHold.shouldHoldLine (1.1–12T)` via `applyFormationHold:839`, `pursuit latch (:558)`, `slotlessHolds/breakForPrey/matePressed`.

### Q5. Bliskość statyków — 5 linijek na to samo
`buildingVetoTiles 8.0` / `staticDressTiles 8.0` / `staticPushTiles 10.0` / `leash.staticVetoTiles 8.0` / `standTiles 7.8/9.1/6.6/15.2` / `keepOff 13.1+2.0` / `sunkenTrap 7.1` / `staticOutgunned` / `nearestHittableStaticTiles` (tylko `isStaticDefense && canAttack`) vs marszowe `isBuilding`. Raz `isBuilding`, raz `isStaticDefense`, raz `isCombatBuilding + attacksGround`.

### Q6. Suicide
`SuicideMission.assign/isActive/held/squadInZone` (`:31,40,85,87`) — po fixie oddsy 30/40, memo per frame; ale czytelnicy biorą różne funkcje: `MarchGates` ← `unit.isSuicide` (commit), `MarchOrders.templarLeg/outlier/join` ← `suicide: Boolean` z `assign`, `NoRetreat`/`engage`/`dragoonScreen` ← `held`. `agent.commit` raz ustawiony zostaje.

### Q7. Kite vs volley vs close
`KiteDecision.decide` — jedyny werdykt (po refaktorze). Bramki wejścia dalej głosują osobno: `VolleyDuelStage (shouldVolley)`, `Abuse (canAbuse + spacetime)`, `SuperKite (Wraith/Muta)`, `TankHug/Hold`, `KiteAway always-move`. `FightFlow.read.kiteWanted` czyta ten sam werdykt, ale `closeCalled` liczy z `threats` niezależnie.

### Q8. Kto jest ofiarą (jeden slot, ~19 pisarzy w ramce)
Kolejność w `Combat.acquireTarget (:416-481)`: `releaseStale → ReaverTargets → choose (ladder, tylko gdy pusto) → re-choose przy packFighting (:463) → WallBreach → EnemyWallIn (True blokuje Protoss/Break) → ProtossWallIn → BreakTerranWallIn → spreadWorkers → choosePerch`. Potem w dispatchu: `AlwaysAttack → DTHunt → Brawl → Hunt/Search/Clear`. Re-pick przy wydaniu (`closeIn` designate `≤0.15 range`) USUNIĘTY 2026-12-01 (12 gier smoke: zero designacji). `BeDarkTemplar`/`BeReaver` piszą poza `acquireTarget`. Ostatni writer wygrywa.

### Q9. Templar
`templarLeg` (escort 3.0 vs push do spearheada 120+; ladder-only) vs `ClusterRejoin` standoff dla loaded vs `spellIntent` vs `StormStand` vs `PsionicStorm.canCast` w `shouldHold`. Trzy miejsca decydują, gdzie stoi ten sam hull.

### Q10. Archipelag latchy
`MarchDress.dressing/outlier/farWaiting`, `CatchUpMarch`, `LoneMarch`, `SuicideMission.mission`, `dressLatch/packFightLatch`, `zealotLeash`, `operateLatch`, `pursuit`, `forbiddenLatch`, `yielding (artillery)`, `TankVerdict`, DT/wall/hunt latche, `ReengageLatch`, `RetreatHold`. Osobne okna (3f/8f/24f/48f, 1–2T) bez wspólnego zegara.

## 2. Duplikacja rozkazów i zbędne wykonania (co mierzymy przed kasowaniem)

1. Podwójne drzwi: `Commander.move/attack/hold/forceTo` wołane z nogi i z `CommanderEngage.closeIn` / `CombatManeuvers` w tej samej ramce — liczy `IssuedOrderFuse`, nazywa `DuelBlank/MotionMismatch`.
2. Podwójny pick: `Target.choose` wywoływany przy pustym slocie i przy pack-fight co ramkę (re-pick przy wydaniu usunięty 2026-12-01) — do scalenia w Etapie 3.
3. Podwójne skany: `With.units.enemy/ours` filtrowane per jednostka per noga (budynki + skim 12T w pushu liczony w 3 nogach + suicide). Memo tylko w `SuicideMission`.
4. Podwójne ticki busa: `RetreatVerdict.update` z marszu i z techniki (last-writer-wins + hold maskuje).
5. Martwe nogi: `CoolingSlide` (vs Zerg/Terran stoi, tylko `Declined`), `openingHolding` (retired), `LoneMarch` (disabled), `CrucialShoot` (seam zawsze false — shadow mierzy lukę).
6. Rozjazdy vintage: `shouldFight` z poprzedniej ramki w marszu vs świeży w technice; `marchHome` czytany w duelu z wczorajszym terminusem.

## 3. Plan (etapy, każdy: pomiar → kernel/ bus → kasowanie nóg → testy → UMS)

- Etap 0 — słownik i bramy: zamrozić `act/probe`; bramki DONE: zero `DuelBlank` z winy stanu, zero `RetreatSplit` sustained, zero `OrderShadow` sustained, base + StarEngine zielone.
- Etap 1 — retreat/motion: głos mirror-zealotów scalony (FightRules.zealotDuel); pisarze spoza vote przeanalizowani: BeRushingZealot (tylko ladder - kolejka), Cast (NIE duplikat noEnergy: obejmuje uzbrojonych casterów - kolejka na grę ladderową), dodge (wyjątek survival, usankcjonowany jak boarding), BeMutalisk/GetRepaired (inne rasy, poza zakresem). Single advance: fold utrzymany (AdvanceSplit benign, suite pinują).
- Etap 2 — ściana: `shouldPushThrough` jedynym deciderem; `buildingVeto/staticDress/standTiles/sunkenTrap/staticOutgunned` delegują (nie obok). Jeden predykat budynku + jedno okno 12T. Nogi AdjustLine/behind-goons/Standoff-hold/dress-wait tylko czytają. DONE 2026-12-01: jeden skan `MarchDress.wallScan` (nearestEnemyBuildingTiles + localSkim w oknie 12T) zamiast 4 identycznych inline (AdjustLine, behind-goons, standoff-hold, dressLeg); leash-veto czyta `staticDressTiles` (jeden dom na 8T). Progi per pytanie zostają osobno (7.1 trap vs 9.1 hold vs 8.0 veto - różne pytania, reg. 11). Base 1630; UMS Sunkens 1-1 (12-kill grind) + ZealDrag 1-1 - zero high-priority errors; wipe 0-kill f~600 w 3/4 gier Sunkens to wariancja mapy (kod filter-identyczny, diff-verified; grind na tym samym jarze) - tripwire w kolejce, nie revert.
- Etap 3 — target: `acquireTarget` = jeden `pick` (ranking: ladder/focus/wall/reaver) + `hold` (reszta ramek). Wall-e i spread jako kandydaci, nie nadpisania. `toAttackSource` jedynym śladem. Miara: brak zmian picku bez kill/visible w logach.
- Etap 4 — kite/close/volley: `KiteDecision` właścicielem „czy kite”; gate'y bramkami odczytu - audyt 2026-12-01: kiteGate i werdykt wołają ten sam kernel tymi samymi wejściami (DuelScope wspólny). Tripwire KiteGate zostaje kontraktem live.
- Etap 5 — misja/templar: wszyscy czytają `SuicideMission.held` (commit mission-owned, czyszczony przy ordered abandon + odds 30/40 - DONE, kod + suite + UMS); commit czyszczony przy release/overmatched. Templar: `SquadRally.shouldPush` jedynym wyborem pozycji (march-side templarLeg + duel-side rejoin/advance-gate bramki na ten sam werdykt + spellIntent - DONE). StormStand (hold-vs-retreat przy canCast) zostaje osobno: inne pytanie niż pozycja, ladder-gated (brak UMS HT coverage) - kolejka.
- Etap 6 — latche: tabela okien w sekcji 6 poniżej (jeden dom na pytanie); scalanie tylko parami z udowodnionym flapem na grze (reg. 4 - puste scalanie to ceremonia). Scalone: RetreatVerdict bus, MotionVerdict bus, SuicideMission latch+odds+commit, openingHolding usunięty, hunt latch, StickyAnchor. Reszta czyta współdzielone werdykty.

Weryfikacja każdego etapu: kernel czerwony→zielony (wiele asercji na test) → base → StarEngine → jar → `ums-batch.sh` (Sunkens + ZealDrag + mirror): zero high-priority errors, zero splitów w ledgerach, mechanizm w logach.

## 4. Pytania do właściciela (tylko poważne decyzje architektoniczne)

Po przeglądzie z 2026-12-01: **zero otwartych pytań architektonicznych.**
Wszystko poniżej zostało rozstrzygnięte samodzielnie albo przeniesione tam,
gdzie naprawdę należy (kolejka game-gated / plan etapów). Reguły-konwencji
przy każdym rozstrzygnięciu.

1. ~~`isBuilding` vs `isStaticDefense` vs `hittable static`~~ — ROZSTRZYGNIĘTE
   (dress-veto: każdy budynek; holdy ogniowe tylko hittable-static).
   Decyzja programistyczna w ramach reg. 8/11, zaimplementowana i zwalidowana UMS.
2. ~~Masonry vs lingi dla zealotów na Sunkens~~ — NIE JEST pytaniem
   architektonicznym, tylko doktryną wymagającą gry (reg. 4: nigdy w ciemno).
   Przeniesione do `queue.md` jako pozycja game-gated A/B. Bez gry nie ma decyzji.
3. ~~`CrucialShoot`: implementować czy kasować?~~ — ROZSTRZYGNIĘTE samodzielnie:
   faza ZOSTAJE (kolejność pinuje `FightFlowOrderSuite`, w środku realnie jeździ
   `AlwaysAttackStage`; reg. 8: nie przepisywać działającego). Seam zostaje
   `false`, lukę mierzy `OrderShadow` (reg. 15: diagnostyka przez ledger).
   Zero zmian w kodzie.
4. ~~`closeIn` designate re-pick~~ — ROZSTRZYGNIĘTE usunięciem (Etap 3, Q8):
   TargetDesignate ledger przez 12 gier smoke (6 map) czytał zero designacji —
   duel podchodzi manewrami i Volley, nigdy oknem 15% range. Gałąź + margines
   + suite usunięte (ledger, który to udowodnił, też — scaffolding, który
   udowodnił tezę, odchodzi). Fallback (plain move / attackMove) robił 100%
   pracy już wcześniej. Base 1615; A/B: mirror VICTORY, 3Zeal 2-0 z FallbackDying,
   Sunkens bez zmian tekstury, zero high-priority errors.

## 5. Wykonane (log pracy, najnowsze na dole)
- 2026-11-30: SlotDiscipline 8T → delegacja do MarchDress (jedna implementacja) + test własności 8T/12T (SlotDisciplineSuite). Base 1616.
- 2026-11-30: martwy `holdOpening` + latch + `openingHoldFrames` usunięte (zero callerów produkcyjnych). Base 1616.
- 2026-11-30: `dressLeg` staticNear `isStaticDefense` → `isBuilding` (depot wall już nie pozuje). Base 1616; UMS ZealDrag 1-1, Sunkens 0-1, zero high-priority errors.
- 2026-12-01 (Etap 1, Q1): głos mirror-zealotów scalony do FightRules.zealotDuel (nowa grupa po cannotFight, stringi mózgu verbatim) przez FightOrFlee.zealotDuelFacts; BeZealotVsZealot nie pisze już decideFight (0 writerów poza vote), trzyma tylko pick do Etapu 3. Base 1617 (FightRulesSuite +1 test). UMS 3Zeal_v_3Zeal A/B: baseline 1-1 (FallbackDying x4) vs merge 2-0 (FallbackDying x3+3), low-only errors - te same powody, jeden writer.
- 2026-12-01 (join-vs-rejoin, ladder Crona): trailing reinforcements handlowały Move z ForceRejoin co 2 klatki przez 2000+ klatek (DuelStarvation 2000-3000f na kadłub). Fix: ten sam latch (CatchUpMarch.catchUp) i ta sama kotwica (catchUpAnchors + behindAlphaTiles, jeden dom) w gate marszu i w nodze duelu - nogi zgadzają się z konstrukcji. Base 1625 (CatchUpMarchSuite +1 test); UMS mirror czysty tam, gdzie paki trzymają się razem.
- 2026-12-01 (Etap 3, Q8): martwy re-pick w `closeIn` usunięty (gałąź + `designateMarginShare/shouldDesignate` + suite + ledger): 12 gier smoke, zero designacji. Base 1615; smoke 6/6 map fought (2-0, 2-0, 1-1, 1-1, 0-2 known-open, 0-2 mop-up-stall), zero high-priority errors.
- 2026-12-01 (1DragWounded, przyczyna ściany): steady heading trzymał prostą w ścianę (odświeżenie co 8f tylko re-synchronizuje; pogoń z tyłu = świeży ≈ trzymany), fallback clampował do ściany, dedup rozkazów dawał 1 Move na ~34f. Fix: `KiteEngine.pickWallSlide` (czysty kernel: strona wolna + dalsza od wroga, obie zablokowane = docisk) + seam `wallSlide` w gałęzi cruise. Base 1616 + KiteEngineSuite (macierz 6 asercji) + StarEngine KiteDecision 5/5. UMS: ściana zniknęła (śmierci w centrum 43,46/44,44 zamiast rogu 26,61); reszta to wyścig DPS 1-2 volley (doktryna, nie bug - wpis w kolejce).
- 2026-12-01 (Drag_v_LingsUpg, unieruchomienie): samotny ocalały ze zwietrzałym ghostem stał ~2700 klatek (hunt odmawia ghostów w paśmie, Walk wymagał techniki Walk, veto stanu, brak squada). Fix: backstop mop-up w WalkStage tylko na nieodebranych klatkach, tylko dla samotnych (paki bit-identyczne) + `SearchBehavior.shouldSearch` (czysty kernel) + lone walk-down widocznych mobilnych (świeży ghost przy widocznym wrogu nie pinuje, bo hunt stoi). Base 1624 (SearchBehaviorSuite 8 asercji). A/B: bez searcha 0-2 timeouty ze stuck 1043/950/944f przy 38-39 killach; z searchem VICTORY 40/3 + timeouty aktywnego grindu (max stuck 142f, zero statues).
- 2026-12-01 (smoke pełny na drzewie z oboma fixami, 6/6 map): 15Drag 1-1 + 1-1 + 0-1 (10/15; wariancja w paśmie 5-10 vs historyczne 6-14), 1DragWounded 0-2 + 0-2 + 1-1 (PIERWSZY WIN f530), LingsUpg 0-2 + 1-1 + 0-2 (WIN 40/3 + timeouty grindu), 1Drag 1-1 + 1-0, ZealDrag mirror 2-0 + 1-1 + 1-0, LingsHydra 2-0 + 1-1. Zero high-priority errors wszędzie, zero NOATTACH w finale. Wniosek: bugi kształtu (ściana, statua) naprawione i zwalidowane; reszta to wariancja duel-map + otwarta doktryna (flee-first bar, mop-up coverage) z kolejki.
- 2026-12-01 (Etap 2, leash): leash nie znał odwrotu - ZealotLeash/Retreat handlowały 126 razy na ladderze, bo rejoin ma bramkę shouldRetreat, a leash nie. Bramka combat.shouldRetreat w nogę (lustro rejoina). Base 1625; UMS ZealDrag VICTORY 32/3, leash strzela, zero high-priority.
- 2026-12-01 (Etap 2, wallScan): 4 identyczne skany budynku (AdjustLine, behind-goons, standoff-hold, dressLeg) + 3 identyczne sumy skim w oknie 12T scalone w MarchDress.wallScan (thin seam jak KiteSituation.read - bez suite, bo TestKit nie sięga With.units); leash-veto 8.0 czyta MarchDress.staticDressTiles. Diff-verified filter-identyczne. Base 1630; UMS Sunkens + ZealDrag batch zero high-priority; patrz tripwire Sunkens w kolejce.

## 6. Tabela latchy (Etap 6, stan na 2026-12-01)

Jeden dom na pytanie. Kolumny: holder | wejście / wyjście | kto czyta.
Legenda: f = klatki, T = tile. Busy (RetreatVerdict 24f, MotionVerdict 3f downgrade,
ClusterPosture minWithdraw 48f, TankVerdict 2.0/1.5, Hunt 72f stale) pinują
kontrakty w suite'ach; nogi czytają, nigdy nie wyliczają obok.

| Pytanie | Holder | Wejście / wyjście | Czytelnicy |
|---|---|---|---|
| Odwrót armii | RetreatVerdict bus | ostro wchodzi, 24f po ostatnim fighcie puszcza; UMS <240f nigdy | technika, marsz, FightFlow.read, CombatEngagement |
| Pozwolenie na odwrót | RetreatAllowed | score<180 lub hard-counter + armed ≤12T (jednostka: hp≤35 zawsze) | oba ticki busa |
| Ekspedycja | RetreatExtraPenalties | <12 wojów i ≥45T od mainu → ×0.75; mnożnik 0.6-1.0, floor 48f | technika, marsz, posture (ten sam vintage) |
| Właściciel nóg | MotionVerdict bus | Withdraw>Duel>Dress>Advance; w górę ostro, w dół po 3f | marsz (tick), technika, duel, FightFlow.read, Hunt |
| Postawa klastra | ClusterPosture latch | startWithdraw<0.35 / stop>0.65, coverage≥0.5, fight≥1.5 (histereza 0.2), minWithdraw 48f | FightOrFlee fallback, technika, marsz, duel advance |
| Misja suicide | SuicideMission latch + odds | wchodzi w bazie (15T/30T), puszcza 2T dalej lub przy oddsach <30 (wejście ≥40); commit trackowany, PerGame reset | NoRetreat, advance, ekrany, marsz (wszyscy czytają held) |
| Dress-wait lidera | MarchDress.dressing | wchodzi >2.5T przed mean, puszcza <1.5T | dressLeg (marsz) |
| Outlier | MarchDress.outlier | wchodzi >2.5T, puszcza <1.5T (osobny dom, ten sam kształt) | outlierLeg, outlierStandsDown (duel+terminal czytają to samo) |
| Far-wait (UMS PvP) | MarchDress.farWaiting | luka w (range, range+5T], puszcza ≤range lub >range+6T | farWaitHolding, MotionVerdict |
| Dołączenie | CatchUpMarch | wchodzi 6T za alphą, puszcza w 4T | marsz (gate i werdykt - ten sam predykat) |
| Samotny marsz | LoneMarch | wchodzi >17T, puszcza <13T (15T do decyzji) | roam gate (DISABLED w MarchGates - czeka na rozkaz) |
| Dress (duel) | ApproachEnemyFormation.dressLatch | wróg w 12T (15T vs siege), puszcza +1.5T | Formation gate, Close outerGate (współdzielone) |
| Pack-fight | ApproachEnemyFormation.packFightLatch | dowolny znak walki, puszcza gdy WSZYSCY czysto (2.0/3.5T) | Formation eligible |
| Leash zealota | ZealotLeash latch | past leash (5.5/3.8/0.5), puszcza w releaseFor | leash leg |
| Rejoin klastra | ClusterRejoin operateLatch | 8T z ofiarą / 14T bez ofiary | rejoin leg |
| Pościg | CombatEngagement.pursuit | cel za 12T, puszcza w zasięgu/płodze/kontakcie | breakFormation |
| Zakazany odwrót | NoRetreat.forbiddenLatch | wróg na/past natural choke, puszcza z marginesem | oba ticki busa, standGroundNow |
| Artyleria keep-off | ArtilleryKeepOff.yielding | wchodzi w keepOff (13.1+2.0 wound), puszcza +1.0T | keep-off noga |
| Werdykt czołgowy | TankVerdict | walcz ≥2.0 / 1.5, wracaj poniżej; dead-zone zawsze walczy | technika (Leave→Fallback), keep-off veto |
| Hunt mop-up | HuntBehavior latchedTarget/StickyAnchor | trzyma świeże (≤72f), puszcza martwe/stare/kontakt | WalkStage gate (huntLatched), search defer |
| Re-engage | ReengageLatch | trzyma Flee do clear+5T i werdyktu fight (lub confidence>0.5) | drabina techniki (latch leg, mierzony przez RetreatSplit) |
| Rally radialne | SquadRally.isRallyingLatched | wchodzi radius+0.5T, puszcza radius-0.5T (Reaver +5T) | rallyLeg |
| Cohesion | ClusterCohesion | mustRejoin 8T z ofiarą / shouldRejoin 14T bez | rejoin-legowisko (obok operateLatch - kandydat do scalenia, czeka na flap) |
| Screen dragoonów | SquadState.screenHolds | blades istnieją + our spokój + blades w kontakcie | march + outerGate + formation (współdzielone) |
| Wyczekiwanie ściany | MarchDress.shouldPushThrough | statyk ≤10T + even odds (brak latcha - budynki nie oddychają) | AdjustLine, behind-goons, Standoff-hold, dress-wait |
| Flee powietrza | FleeRelocation | brak postępu 0.5T przez 72f → skręt 90° | corsair/shuttle flee (współdzielone) |
| Corner guard | CornerAntiStuckGuard | strefa 10/15/20T (default/shuttle/corsair), blend 2:1 | AirFlee fleePixel/fleeScored (współdzielone) |

## 7. Etap 3 RESZTA (do fazy mapowej; nie ruszać bez gry ze ścianą)

Stan: designate usunięty, re-pick pack-fight + spreadWorkers + brain-picki działają,
każdy pinowany osobno (FocusMemory/TargetPick/WorkerSpread suite'y).
Zostało: wall-e jako kandydaci rankingu zamiast nadpisań.

Kolejność dziś (`Combat.acquireTarget`): release → Reaver → choose (tylko pusty slot)
→ re-choose (pack-fight) → WallBreach → EnemyWallIn (True blokuje Protoss/Break)
→ ProtossWallIn → BreakTerranWallIn → spreadWorkers → choosePerch. Potem w dispatchu:
AlwaysAttack → DTHunt → Brawl → Hunt/Search/Clear. Ostatni writer wygrywa.

Docelowo: jeden ranking (`Target.choose` + strata jako filtry, reg. 19), jeden pick,
hold do zwietrzenia. Kroki, każdy z suite + grą:
1. Wall-e jako filtry-strata w ladderze (zachować priorytet: breach > wall-in > break),
   BEZ natychmiastowych `Commander.attack` w nogach - nogi stawiają kandydata,
   duel wydaje rozkaz. Wymaga: ladder PvT (depot chew) + PvP (wall-in) + UMS Sunkens.
2. BeDarkTemplar/BeReaver picki → strata ladderu (masonry vs guns tradeoff).
   Wymaga: ladder PvP (DT) + gry z Reaverem.
3. Re-pick przy pack-fight zostaje (to synchronizacja slotu z FocusMemory, nie
   drugi picker) - pin w FocusMemorySuite już jest; nie ruszać.

NIE robić teraz: zmiana kolejności wydań bez gry ze ścianą donates depot/chew
albo staje przed murem (dowód: WallStand/Rallying flap z kolejki).
