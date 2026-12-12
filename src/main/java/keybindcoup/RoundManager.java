package keybindcoup;

/**
 * Owns the round state machine (spec section 5, section 16.2).
 *
 * <p>M1 skeleton: the phase is always {@link Phase#IDLE} and no timer runs yet.
 * Tick-driven transitions, deadlines and the ballot land in M2/M3; transitions
 * will be pure functions of (now, deadline, votes) so they stay testable.</p>
 */
public final class RoundManager {

	/** The six phases of the core loop (spec section 5). */
	public enum Phase {
		IDLE, NOMINATION, VOTING, RESOLVE, ACTIVE, RESTORE
	}

	private Phase phase = Phase.IDLE;
	private int roundId = 0;

	public Phase phase() {
		return phase;
	}

	public int roundId() {
		return roundId;
	}
}