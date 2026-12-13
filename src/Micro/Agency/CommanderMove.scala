package Micro.Agency
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.{Pixel, Points, Tile}
import Micro.Coordination.Pushing._
import ProxyBwapi.Orders
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Micro.Actions.BehaviorContract
/** See Commander: role-grouped delegates behind the facade. */
object CommanderMove extends BehaviorContract {
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  private[Micro] def doNothing(unit: FriendlyUnitInfo): Unit = {
    if (unit.unready) return

    CommanderCore.sleep(unit)
  }
  private[Micro] def stop(unit: FriendlyUnitInfo): Unit = {
    unit.agent.setRideGoal(unit.pixel)
    CommanderCore.leadFollower(unit, stop)
    if (unit.unready) return

    CommanderCore.issueOrder(unit, OrderIssuer.MoveStop) {
      unit.bwapiUnit.stop()
      Debugging.FlapLedger.note(unit.id, unit.unitClass.toString, Debugging.FlapLedger.HoldKind, With.frame)
      CommanderCore.sleep(unit)
    }
    unit.resetSticking()
  }
  private[Micro] def hold(unit: FriendlyUnitInfo): Unit = {
    unit.agent.setRideGoal(unit.pixel)
    CommanderCore.leadFollower(unit, hold)
    if (unit.unready) return
    if ( ! Zerg.Lurker(unit) && CommanderCore.autoUnburrow(unit)) return

    // The sleep below rides inside the bid on purpose: in capture mode a
    // slept frame must stay open for the other bidders, the resolve puts
    // the frame to sleep through the winner instead.
    CommanderCore.issueOrder(unit, OrderIssuer.MoveHold) {
      if (unit.velocity.lengthSquared > 0 && unit.order != Orders.HoldPosition) {
        unit.bwapiUnit.holdPosition()
        Debugging.FlapLedger.note(unit.id, unit.unitClass.toString, Debugging.FlapLedger.HoldKind, With.frame)
      }
      if (unit.matchups.targetsInRange.nonEmpty) CommanderCore.sleepAttack(unit) else CommanderCore.sleep(unit)
    }
  }
  // We used to refuse to issue commands to Photon Cannons due to inadvertent attack cancelling.
  // It looks like we've fixed that by using a 6-frame stopFrame
  //
  // Via Ankmairdor, the iscript for Photon Cannon attacks:
  // PhotonCannonGndAttkInit:
  //   playfram           2
  //   wait               2
  //   playfram           1
  //   wait               2
  //   playfram           3
  //   wait               2
  // PhotonCannonGndAttkRpt:
  //   wait               1
  //   attack
  //   gotorepeatattk
  //   ignorerest
  //
  // on first frame of attack, the animation runs twice
  // so there is 6 frame delay for first attack and 0 frame delay for continued attacks, also no non-interruptible section so additional commands can interupt an attack
  // though the biggest optimization would be issuing an attack command rather than waiting for them to autotarget
  // though I suppose with latency, this can backfire a small percentage(about 1/15 or 2/15) of the time and result in fewer attacks
  //
  // on average issuing an attack command that arrives on the first frame that a target is available will save 7 frames
  // if you wait until a target is in range to issue attack, you save an average of 3 frames (LF3)
  // if you waited to issue attack and the tower autotargets before your order arrives, you lose at least 22 frames(cooldown)
  private[Micro] def attackMove(unit: FriendlyUnitInfo): Unit = attackMove(unit, unit.agent.destinationNext())
  private[Micro] def attackMove(unit: FriendlyUnitInfo, destination: Pixel): Unit = {
    unit.agent.setRideGoal(destination)
    CommanderCore.leadFollower(unit, attackMove(_, destination))
    unit.agent.tryingToMove = unit.pixelDistanceCenter(destination) > CommanderCore.tryingToMoveThreshold
    if (unit.unready) return

    val to = CommanderOrder.adjustDestination(unit, destination, remember = true)
    if (CommanderCore.autoUnburrowUnlessLurkerInRangeOf(unit, to)) return
    // Auto-acquiring a target changes AttackMove to AttackUnit; retain the original movement goal.
    val alreadyAttackMovingThere = (unit.order == Orders.AttackMove && unit.orderTargetPixel.exists(_.pixelDistance(to) < 128)) || (
      unit.order == Orders.AttackUnit && Option(unit.bwapiUnit.getLastCommand).exists(command =>
        command.getType == bwapi.UnitCommandType.Attack_Move && ! command.isQueued && new Pixel(command.getTargetPosition).pixelDistance(to) < 128))
    // Cruise control (owner order, 5Drag_v_Lings): a cruising
    // attack-move keeps cruising - re-issuing on a drifting goal
    // resets acceleration every wake and the chase never closes.
    // Same rule as the move door; auto-acquire keeps the shot either
    // way. Stuck and standing hulls re-issue instead of coasting.
    val movedRecently = ! unit.canMove || unit.pixel != unit.previousPixel(2)
    lazy val distTiles = unit.pixelDistanceCenter(to) * Maff.inv32
    lazy val onCourse = Math.abs(Maff.normalizePiToPi(unit.angleRadians - unit.pixel.radiansTo(to))) <= OrderContinue.headingConeRadians
    val continuing = OrderContinue.attackMoveContinues(
      alreadyAttackMovingThere,
      movedRecently,
      OrderContinue.holdsCourse(distTiles, onCourse),
      unit.seeminglyStuck)
    if ( ! continuing) {
      // Drill order commitment (owner order): same twin-swap guard as
      // the move door - a cruising attack-move keeps cruising, and a
      // hull ordered moments ago keeps its order instead of restarting
      // acceleration every wake. Dodges always go through.
      val dodging = unit.agent.receivedPushPriority() >= TrafficPriorities.Dodge
      if ( ! dodging && alreadyAttackMovingThere && OrderContinue.holdsDrillOrder(
        Tactic.Squads.MarchOrders.isDrilling(unit),
        OrderContinue.isTravelOrAttackOrder(unit.agent.lastOrderKind),
        With.frame - unit.agent.lastOrderFrame)) {
        Debugging.Probe.note("Move", unit.id, "drillhold")
        CommanderCore.sleepAttack(unit)
      } else {
        CommanderCore.issueOrder(unit, OrderIssuer.MoveAttackMove) {
          unit.bwapiUnit.attack(to.bwapi)
          Debugging.FlapLedger.note(unit.id, unit.unitClass.toString, Debugging.FlapLedger.AttackMoveKind, With.frame)
          CommanderCore.sleepAttack(unit)
        }
      }
    } else CommanderCore.sleepAttack(unit)
  }
  private[Micro] def patrol(unit: FriendlyUnitInfo): Unit = patrol(unit, unit.agent.destinationNext())
  private[Micro] def patrol(unit: FriendlyUnitInfo, destination: Pixel): Unit = {
    unit.agent.setRideGoal(destination)
    CommanderCore.leadFollower(unit, patrol(_, destination))
    unit.agent.tryingToMove = unit.pixelDistanceCenter(destination) > CommanderCore.tryingToMoveThreshold
    if (unit.unready) return

    val to = CommanderOrder.adjustDestination(unit, destination, remember = true)
    if (CommanderCore.autoUnburrowUnlessLurkerInRangeOf(unit, to)) return

    CommanderCore.issueOrder(unit, OrderIssuer.MovePatrol) {
      unit.bwapiUnit.patrol(to.bwapi)
      Debugging.FlapLedger.note(unit.id, unit.unitClass.toString, Debugging.FlapLedger.MoveKind, With.frame)
      CommanderCore.sleepAttack(unit)
    }
  }
  private[Micro] def move(unit: FriendlyUnitInfo): Unit = move(unit, unit.agent.destinationNext())
  private[Micro] def move(unit: FriendlyUnitInfo, tolerancePixels: Double): Unit = move(unit, unit.agent.destinationNext(), tolerancePixels)
  /**
   * Explicit interrupt for gate-proven withdrawals (contact kites): a
   * standing firing solution never vetoes these - the gate already
   * proved moving beats the volley, and the gun is cooling anyway.
   */
  private[Micro] def moveOverriding(unit: FriendlyUnitInfo): Unit =
    move(unit, unit.agent.destinationNext(), 32.0, true)
  /** Stuck sidestep, in tiles (owner order): a hull failing to move
    * for 24f+ grinds into its own clump or a wall - jogging the goal
    * laterally forces BW to compute a new path around instead of
    * pushing the same blocked ray. Holds one side for two dozen
    * frames (BW needs several to path), then tries the other. */
  val stuckJogTiles: Double = 1.5

  /** Stuck-jog side window, in frames: one side holds this long. */
  val stuckJogWindowFrames: Int = 24

  /**
   * Stuck-jog goal (pure pixels for the suite): the goal offset
   * perpendicular to the approach, alternating sides by window so a
   * one-sided jog never pins the hull against the next wall. Raw
   * pixels - the caller snaps to walkable.
   */
  def stuckJogGoal(unitId: Int, frame: Int, from: Pixel, goal: Pixel): Pixel = {
    val side = if ((unitId + frame / stuckJogWindowFrames) % 2 == 0) 1.0 else -1.0
    goal.radiateRadians(from.radiansTo(goal) + side * Math.PI / 2, stuckJogTiles * 32.0)
  }
  private[Micro] def move(unit: FriendlyUnitInfo, destination: Pixel, tolerancePixels: Double = 128, overrideFiringSolution: Boolean = false): Unit = {
    // Adjust even while unready: transport coordination below still needs the destination.
    // Stuck sidestep (owner order): a hull failing to move grinds the
    // same blocked ray - jog the goal laterally so BW computes a new
    // path around the clump instead. Travelers only (far goal);
    // arrivals and fliers keep today's point.
    val to = {
      val adjusted = CommanderOrder.adjustDestination(unit, destination, remember = unit.ready)
      if (unit.seeminglyStuck && ! unit.flying && unit.pixelDistanceCenter(adjusted) > 3 * 32)
        stuckJogGoal(unit.id, With.frame, unit.pixel, adjusted).walkablePixel
      else adjusted
    }
    unit.agent.setRideGoal(to)
    CommanderCore.leadFollower(unit, move(_, to))
    unit.agent.tryingToMove = unit.pixelDistanceCenter(to) > CommanderCore.tryingToMoveThreshold
    Debugging.SlowAlone.noteIfSlowAlone(unit, to)
    if (unit.unready) {
      if (unit.pixelDistanceCenter(to) > 3 * 32) {
        Debugging.Probe.note("Move", unit.id,
          f"unready gap ${unit.pixelDistanceCenter(to).toInt} final ${unit.pixelDistanceCenter(unit.agent.destinationFinal()).toInt} order ${unit.order}")
      }
      return
    }

    // Drill freeze (owner order, extraordinary formation): while our
    // squad drills, no march order may take a hull nearer to any visible
    // enemy - fallbacks and rejoiners walk away or laterally by
    // construction, so a destination closing on the foe is always a
    // stale march goal, never the drill. Formation steps are exempt:
    // the slot is the plan, never a march order to veto. Retreats keep
    // their own way out: the verdict owns those frames.
    if (Tactic.Squads.MarchOrders.isDrilling(unit) && ! unit.agent.formationStep &&
      ! Tactic.Squads.Decisions.RetreatVerdict.held(unit.id, With.frame)) {
      val foeNear = Maff.minBy(With.units.enemy.view.filter(e =>
        e.alive && e.likelyStillThere && e.visible && e.unitClass.isWarrior))(
        unit.pixelDistanceEdge(_))
      foeNear.foreach(foe => {
        if (unit.pixelDistanceEdge(foe) - to.pixelDistance(foe.pixel) > 32.0) {
          // Rejoin exemption (owner order, proven on ladder): a
          // destination nearer to the own pack than the hull stands is
          // a rejoin, not a charge - the freeze keeps drillers from
          // walking out at the foe, never from walking home. Ladder
          // proof over the reverted A/B (which never reproduced on UMS):
          // 2598 rejoin-vetoed frames with the centroid as the goal
          // (toPack 0.0 vs unitPack 27.8, crawling home at a third
          // speed), zero outward. Outward goals keep the veto below,
          // and the tripwire beside it now counts only those.
          val rejoining = unit.squad.exists(squad => {
            val home = squad.centroidGround
            ! OrderContinue.drillFreezeVetoes(
              closesOnFoe = true,
              toPackDistTiles = to.pixelDistance(home) * Maff.inv32,
              unitPackDistTiles = unit.pixelDistanceCenter(home) * Maff.inv32)
          })
          if ( ! rejoining) {
            unit.squad.foreach(squad => {
              val home = squad.centroidGround
              Debugging.ErrorLedger.note(
                "drillFreezeHold.at." + unit.unitClass.toString,
                Debugging.ErrorLedger.Priority.Low,
                f"unit ${unit.id} frame ${With.frame} toPack ${to.pixelDistance(home) * Maff.inv32}%.1f vs unitPack ${unit.pixelDistanceCenter(home) * Maff.inv32}%.1f")
            })
            Commander.hold(unit)

            return
          }
        }
      })
    }

    // Never cancel an imminent volley: an attack order on a live target
    // in range owns the frame while the shot is about to leave -
    // re-issuing a move over it trades the volley for a step. Out of
    // range the solution holds too, but only inside the forced band
    // while the victim closes: re-aiming a 5px drift resets turn and
    // windup and the volley never leaves (1Drag_v_1Zeal: f23 ordered in
    // range, f29 closein 5px re-aim cancelled it, damage f49 instead of
    // ~f35). A cooling gun owns nothing: the shot already fired, and
    // standing through the whole cooldown under it pins kiting hulls in
    // place while the presser walks in (1DragWounded: the dragoon stood
    // every cooldown behind its own order and died standing). Kiting,
    // retreats and dodges run after the march and interrupt explicitly
    // when they must.
    if ( ! overrideFiringSolution &&
      (unit.order == Orders.AttackUnit || unit.order == Orders.AttackTile) &&
      unit.orderTarget.exists(t => t.alive && t.visible &&
        OrderContinue.holdsFiringSolution(
          unit.inRangeToAttack(t),
          unit.pixelsToGetInRange(t) * Maff.inv32,
          t.speedApproaching(unit.pixel) > 0,
          unit.framesToBeReadyForAttackOrder(t),
          With.latency.latencyFrames,
          Micro.Actions.Combat.Decisioning.Combat.EngageAdvance.forcedAttackTiles))) return

    if (CommanderCore.autoUnburrow(unit)) return

    if (unit.pixelDistanceCenter(to) <= 8) {
      CommanderTransport.requestUnload(unit)
    }
    if (Terran.Medic(unit) && unit.agent.shouldFight) {
      attackMove(unit, to)
    } else if (unit.pixelDistanceCenter(to) > 3) {
      // Line movement is always an explicit move, never an attack-move
      // (owner order): attack-move auto-acquire breaks formation slots
      // and the volley cadence instead of saving them. Shooting stays
      // with the technique's explicit attacks.
      // Skip re-issuing an identical Move: re-orders
      // reset acceleration and break weapon cooldown alignment (Stardust: one order per unit per frame).
      // Path followers pass a tight tolerance: waypoints advance in small
      // hops, and a wide deadband lets the unit arrive and idle between hops.
      // Arrival flow (PurpleWave): inside 1.8 tiles of the move target,
      // while the final destination lies beyond along the same heading,
      // aim past the waypoint so the unit flows through instead of braking
      // into every hop. Backsteps and true arrivals keep braking.
      val finalPx: Pixel = unit.agent.destinationFinal()
      val aligned = Math.abs(Maff.normalizePiToPi(unit.pixel.radiansTo(finalPx) - unit.pixel.radiansTo(to))) <= Math.PI / 4
      val flowPush = ArrivalFlow.pushPast(unit.tileDistanceCenter(to), unit.tileDistanceCenter(finalPx), aligned)
      val goal = if (flowPush > 0 && unit.order == Orders.Move) unit.pixel.project(to, unit.pixelDistanceCenter(to) + flowPush * 32).walkablePixel else to
      // Order continuation, not just motion: keep the old order while it
      // still takes us there - same target, or a far goal on our heading.
      // A far goal that drifted keeps cruising instead of resetting
      // acceleration every frame; near goals keep the exact point check,
      // so kiting and dodges stay responsive. The heading math runs only
      // past the point check, never on the hot path.
      val orderTarget = unit.orderTargetPixel
      lazy val distTiles = unit.pixelDistanceCenter(goal) * Maff.inv32
      lazy val onCourse = Math.abs(Maff.normalizePiToPi(unit.angleRadians - unit.pixel.radiansTo(goal))) <= OrderContinue.headingConeRadians
      // Stale-order guard (owner order, 1DragWounded): coasting on a stale
      // point while frozen sleeps through volley windows - re-issue when
      // the hull has not moved for two frames instead.
      val movedRecently = ! unit.canMove || unit.pixel != unit.previousPixel(2)
      val continuing = OrderContinue.continuesMove(
        orderIsMove = unit.order == Orders.Move,
        movedRecently = movedRecently,
        orderNearGoal = orderTarget.exists(_.pixelDistance(goal) < tolerancePixels),
        holdsCourse = OrderContinue.holdsCourse(distTiles, onCourse))
      if ( ! continuing || unit.seeminglyStuck) {
        // Drill order commitment (owner order): a hull ordered to move
        // or attack moments ago keeps its order - re-issuing every wake
        // resets BW acceleration and the hull never builds speed, hanging
        // for hundreds of frames instead of finishing the walk. Same
        // goal only (the orderTarget check below): new destinations,
        // explicit interrupts and dodge pushes always go through.
        val sameGoal = orderTarget.exists(_.pixelDistance(goal) < tolerancePixels)
        val dodging = unit.agent.receivedPushPriority() >= TrafficPriorities.Dodge
        if ( ! overrideFiringSolution && ! dodging && sameGoal && OrderContinue.holdsDrillOrder(
          Tactic.Squads.MarchOrders.isDrilling(unit),
          OrderContinue.isTravelOrAttackOrder(unit.agent.lastOrderKind),
          With.frame - unit.agent.lastOrderFrame)) {
          Debugging.Probe.note("Move", unit.id, "drillhold")
          CommanderCore.sleep(unit)
        } else if ( ! overrideFiringSolution && ! OrderContinue.moveThrottleAllows(orderIsMove = unit.order == Orders.Move, frame = With.frame, unitId = unit.id)) {
          Debugging.Probe.note("Move", unit.id,
            f"throttle gap ${unit.pixelDistanceCenter(to).toInt} final ${unit.pixelDistanceCenter(unit.agent.destinationFinal()).toInt}")
          CommanderCore.sleep(unit)
        } else {
          CommanderCore.issueOrder(unit, OrderIssuer.MoveStep) {
            unit.bwapiUnit.move(goal.bwapi)
            Debugging.FlapLedger.note(unit.id, unit.unitClass.toString, Debugging.FlapLedger.MoveKind, With.frame)
            if ( ! unit.flying) {
              CommanderCore.pushThrough(unit, to, TrafficPriorities.Freedom)
            }
            CommanderCore.sleep(unit)
          }
        }
      } else {
        Debugging.Probe.note("Move", unit.id,
          f"hold gap ${unit.pixelDistanceCenter(to).toInt} final ${unit.pixelDistanceCenter(unit.agent.destinationFinal()).toInt}")
        CommanderCore.sleep(unit)
      }
    } else if (unit.pixelDistanceCenter(unit.agent.destinationFinal()) > 3 * 32) {
      Debugging.Probe.note("Move", unit.id,
        f"arrived gap ${unit.pixelDistanceCenter(to).toInt} final ${unit.pixelDistanceCenter(unit.agent.destinationFinal()).toInt}")
      CommanderCore.sleep(unit)
    } else CommanderCore.sleep(unit)
  }
}
