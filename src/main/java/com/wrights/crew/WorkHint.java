package com.wrights.crew;

import java.util.UUID;

/**
 * A job that waits because nobody in a port is set to take its kind of work. Only a hint for the player: nothing is changed by it.
 *
 * @param kind   the kind of job
 * @param wright one in the port that could go now if it was set to
 * @param who    the player's choice under Who does what keeps it home. Else it is what the wright itself is set to take
 */
public record WorkHint(JobType kind, UUID wright, boolean who) {
}
