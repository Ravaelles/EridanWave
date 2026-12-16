package Tactic.Squads.Decisions

object AttackModes {
  trait AttackMode
  object YOLO         extends AttackMode { override val toString = "AllIn"    }
  object RazeBase     extends AttackMode { override val toString = "Raze"     }
  object RazeProxy    extends AttackMode { override val toString = "Deprox"   }
  object PushMain     extends AttackMode { override val toString = "PushMain" }
  object PushExpo     extends AttackMode { override val toString = "PushExpo" }
  object CrushArmy    extends AttackMode { override val toString = "Crush"    }
  object ContainArmy  extends AttackMode { override val toString = "Contain"  }
  object HoldMid      extends AttackMode { override val toString = "HoldMid"  }
  object DefendBase   extends AttackMode { override val toString = "Defend"   }
  object Backstab     extends AttackMode { override val toString = "Backstab" }
  object ClearMap     extends AttackMode { override val toString = "Clear"    }
  object HuntContact  extends AttackMode { override val toString = "Hunt"     }

  /**
   * Forward modes (pure flags for the suite, owner order): these march
   * at the objective steadily instead of milling on consensus - the
   * duel owns contact frames, the march owns the road. Contain, HoldMid
   * and DefendBase hold their ground instead: containing or defending
   * is the mission, never the walk-in.
   */
  def advances(mode: AttackMode): Boolean =
    mode == YOLO || mode == RazeBase || mode == RazeProxy ||
      mode == PushMain || mode == PushExpo || mode == CrushArmy ||
      mode == Backstab || mode == ClearMap || mode == HuntContact
}
