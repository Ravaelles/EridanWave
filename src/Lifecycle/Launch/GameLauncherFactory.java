package Lifecycle.Launch;

/**
 * Single decision point for the game backend. No backend {@code if}-s are
 * scattered across game logic. Defaults to today's behaviour (attach straight
 * to the running game); {@code --launcher=} switches backends:
 * <ul>
 *   <li>{@code none} (default) - attach straight to the running game (ladder, tournaments);</li>
 *   <li>{@code chaos} - Windows, native StarCraft + ChaosLauncher;</li>
 *   <li>{@code wine} - Linux, real StarCraft + ChaosLauncher under Wine.</li>
 * </ul>
 *
 * <p>The Wine environment wins over the flag: the bot client JVM under Wine is
 * started bare (no CLI args carry over from {@code wine-run.sh}), so the flag
 * alone can never route it - but the Wine markers in its environment can.
 * Without this the client falls through to the no-op backend and its global
 * hook (and key relay drain) never starts.</p>
 */
public final class GameLauncherFactory {

    private GameLauncherFactory() {
    }

    public static GameLauncher forConfig(LaunchConfig config) {
        if (isWineClientJvm() || runningUnderWine()) {
            return new WineClientGameLauncher();
        }
        switch (config.getLauncher()) {
            case WINE:
                // Reached only by a Linux JVM (a Wine JVM returns early
                // above): the IDE/supervisor, routed to scripts/wine-run.sh.
                // A Linux JVM must never attach directly - JBWAPI would pick
                // the POSIX connection backend and loop on "Game table mapping
                // not found" forever, never seeing the Wine-side shared memory.
                return new UnixChaosGameLauncher();
            case CHAOS:
                return new ChaosGameLauncher();
            case NONE:
            default:
                return new NoOpGameLauncher();
        }
    }

    /**
     * True when this JVM was started as the Wine game client by
     * {@code scripts/wine-run.sh} (explicit {@code -Deridanwave.wineClient},
     * immune to Wine stripping its own env vars before the Windows process
     * sees them). The client gets no CLI args, so the flag alone can never
     * route it - this marker is the routing signal. The legacy
     * {@code purplewave.wineClient} spelling is still accepted (external
     * launchers may set either).
     */
    public static boolean isWineClientJvm() {
        return "true".equals(System.getProperty("eridanwave.wineClient"))
            || "true".equals(System.getProperty("purplewave.wineClient"));

    }

    /**
     * True for any single-session Wine launch (local wine-run or the
     * scbw Docker harness): the property marker above, or this JVM
     * itself running under Wine. The scbw play_bot launcher does not
     * set the property on every image, and a missing marker left the
     * host JVM parked in the victory screen forever after a won game
     * (measured 2026-12-20: VICTORY at T+5m, host still up at T+29m).
     * Native-Windows ladder/tournament processes see neither signal.
     */
    public static boolean isWineSession() {
        return isWineClientJvm() || runningUnderWine();
    }

    /**
     * True when this JVM itself is a Windows process running under Wine -
     * detected via the env markers Wine sets for its child processes.
     */
    static boolean runningUnderWine() {
        return System.getenv("WINEDEBUG") != null
            || System.getenv("WINEDLLOVERRIDES") != null
            || System.getenv("WINEPREFIX") != null;
    }
}
