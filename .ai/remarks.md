# Owner remarks (living list, newest last; history in git log)

## Infra notes (not a bug in the bot)

(none open - 2026-11-23 SCBW/Wine transient failures retired to git
history 2026-11-24: servers dying in the same second is a host-side
event, not bot logic; grab GAME_* immediately if it recurs)

## Game-gated watch (needs a game, not code)

- Idle fallback terminus: a squadless/slotless hull with no mission
  marches at the withdrawal anchor (middle choke) instead of holding -
  no fix ordered; needs a game showing a lone hull leaving its pack
  for the anchor, then decide hold-vs-rally.
- Retreat 160 deadband: kept; revisit on game evidence.
- Long regroup verdicts: 130-gate scoped to 6+ warriors; melee
  boundary flap still unwatched.
- 14-vs-16 dragoon ball (`ums/rav/protoss/14Drag_v_16Drag.scm`):
  formation + focus trades better but wins unstable; suspects:
  mop-up, partial focus (wings out of shared-target range).

## Parked / blocked
- Reaver pair (owner order 2026-11-22 parked, resumed 2026-12-13): shuttle flee-first + loaded-volley-first (ReaverVolley.mustShoot, cc3cbd2b1) shipped; needs ladder proof. Vote agreement + BoardStalled leg stay suite-pinned.
- Terran maps out of scope (owner order 2026-11-22): Protoss units
  only - Zealots and Dragoons (ZealDrag/1Drag/16Drag/1Zeal/2Zeal/
  Wounded/3Zeal mirrors + StarEngine mirrors below).
- Sim-minus-statics (no contain code in tree), Atlantis suite ports
  (need per-stratum seams), replay reader (opaque engines, screp
  offsets fail; OpenBW re-sim later), krasi0 (needs supportMaps +
  BWTA2 pack).
