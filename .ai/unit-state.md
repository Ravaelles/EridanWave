# Stan jednostki zamiast ifów: AdvanceGate i Close poza fazą walki (living doc)

Status: WDROŻONE 2026-12-04 (P0-P3 + N1-N4), utrzymywane od tego czasu -
NOTE 2026-12-13 (core-cut, doctrine below unchanged): Kite/Search/CrucialShoot phases have no legs in dispatch (stages moved to src-unused/), so Kiting/Closing states fall through to pre-gates and march until a verdict says whether the legs return or the states get cut too. The rest (Dodge-empty, Retreat, Shoot, Dress, Close, March) is structurally unchanged.

kolejne unity (finisher, pack-plant, boxed-plant, arrival-hands-back)
wpinają się w ten sam dispatch bez zmian architektury. Ten plik to
doktryna właściciela (słowo w słowo, do trzymania się) + jak dispatch
działa DZIŚ (stan drzewa na świeży start). Historia wdrożeń w gicie.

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

## Kierunek strukturalny (stan drzewa, nie projekt)

Jeden stan jednostki na klatkę (`UnitState.stateFor` nad
`FightSnapshot.read`), dispatcher puszcza TYLKO rodzinę faz stanu
(`FightDispatcher.groupsFor` + pre-gates Dodge/CrucialShoot/Retreat),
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

## Stan drzewa (co gdzie mieszka)

- Smycz WYCIĘTA 2026-12-12 (stage w src-unused/; zachowanie czeka na werdykt).
- `isAllowedToVolley`: jedno miejsce na pozwolenie salwy (Volley,
  loadedShot, charge). One-touch veto w środku.
- Search WYCIĘTY 2026-12-12 (nogi Hunt/DarkTemplarHunt w src-unused/; mop-up
  nie istnieje, dopóki nikt go nie przywróci).
- Duel-owns-contact: forceAttack + drillOrChase stand down w
  zasięgu+2 (tylko March; hint-skip, rally i brace celowo nietknięte).
- HUD: rozkaz na szaro na górze, 8 ostatnich zachowań z klatkami,
  najnowsze na żółto. Focus-log per UMS mecz (`.ai/behavior-log.md`).
- UMS batch: `scripts/ums-batch.sh`, forensics w `scripts/behavior_audit.py`,
  DeathWatch (pozycje + trafienia per klatka), DuelStarvation
  (loaded/cooling split), VolleyWaste, OrderShadow cień zgody.
