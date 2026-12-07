# Focus race on 4+3Zeal_v_4+3Zeal (measurement only, no doctrine touched)

Source game: out/ums-yieldhold (k6/l7, f860). Foe totals 160hp each.
Ours die at f313/338/371/506/558/675/855. Foe dies at ~f214/263/362/445/514/675.

## Our volley concentration (distinct our-hulls picking the victim, last 60f)

| foe | window      | our pickers              | n  | first hit | died |
|-----|-------------|--------------------------|----|-----------|------|
| 176 | f150-214    | 119 138 183 198 206      | 5  | f112      | f214 |
| 2   | f200-263    | 119 138 172 175 183 198 206 | 7 | f109     | f263 |
| 17  | f300-362    | 119 138 175 183 206      | 5  | f272      | f362 |
| 204 | f380-445    | 119 183 206              | 3  | f288      | f445 |
| 193 | f450-514    | 119 138 183 206          | 4  | f378      | f514 |
| 215 | f610-675    | 119 183                  | 2  | f545      | f675 |

Reads: early kills land 5-7 hulls on the victim (~100f per 160hp kill -
about right for the headcount). Past f380 only 2-4 hulls share a
victim (the rest solo-retreat, chase, or rejoin), so a 160hp kill
costs 130-160f. Foe first-bloods us at f313/338/371 - three kills in
58 frames - while our kills stay ~100f apart. That clustering, not
our aim, is the snowball: their focus collapses a hull per ~20f,
ours grinds one per ~100f+.

## What the doctrine could change (owner call, untouched)

- ZealotFocus designation: cooldown>=12 picks lowest time-to-kill,
  cooldown<12 most-wounded within 1.2 tiles else nearest. The 1.2-tile
  nearest-wounded rule splits volleys across two brawling foes instead
  of finishing the designated victim - the f380+ windows show 3-4 hulls
  on the kill while the pack still fields 5-6.
- Solo-retreat interplay: a hull in per-hull fallback (shipped) duels
  its own target instead of the pack victim - correct alone, but it
  thins the shared volley exactly when the grind needs it most.
- Pack-focus zustand: FocusFire skips melee outright (`melee` gate),
  so zealots never get a pack-wide designation - only the ZealotFocus
  kernel picks, per hull.

## Watch item

Single reps are noisy (k7/l4 win and k1/l7 loss on identical code).
Verdict needs a batch, not one game: rerun the smoke-plus-named set
and compare kill-time distributions, not W-L.
