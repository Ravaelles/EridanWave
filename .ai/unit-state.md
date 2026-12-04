# Stan jednostki zamiast ifów: AdvanceGate i Close poza fazą walki (living doc na pracę po kompresji kontekstu)

Status: zebrane 2026-12-04, NIE zaimplementowane. Najpierw potwierdzić
na żywca z focus-logiem (`.ai/behavior-log.md`), potem budować.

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

## Kierunek strukturalny (do zaprojektowania na świeżo, nie klepać ifów)

Jeden stan jednostki na klatkę (Fleeing / Fighting / Advancing...),
liczony PRZED dispatch z tych samych danych co FightSnapshot, a
dispatcher puszcza TYLKO rodzinę faz tego stanu (rozłączność przez
konstrukcję, nie przez bramki w nogach):

- Fleeing: tylko Dodge + Kite (żadnych plantów/holdów ataku).
- Fighting: tylko Shoot (Volley) + Close-duel, BEZ March i BEZ
  formacji/dress. ForceAttack jako noga FIGHT (nie marszu).
- Advancing: tylko Dress + March, ale start marszu wyłącznie gdy
  żaden wróg w zasięgu+2 (weto już to robi - przenieść na poziom
  stanu zamiast ifa w nodze).

Do rozstrzygnięcia na świeżo (nie ruszane w tej turze):
- gdzie dokładnie liczyć stan (FightSnapshot vs osobny kernel),
- czy Close to noga FIGHT (wtedy zostaje) czy osobna faza do
  wygaszenia (właściciel: niższy priorytet - zdefiniować formalnie:
  Close startuje tylko gdy Volley nie strzela I Kite nie ktituje?),
- co robi fallthrough gdy w kontakcie abstainuje WSZYSTKO
  (dziś: Charge albo stanie - zdefiniować jawnie zamiast milczenia).

## Stan drzewa na świeży start (fakty, nie plany)

WPIĘTE i zielone (baza 1788, StarEngine 26/26):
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
