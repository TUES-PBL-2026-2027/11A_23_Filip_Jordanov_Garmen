package bg.tues.garmin;

import java.io.Serializable;

/** The user of the current session. All data access uses this id. */
public record SignedInUser(long id) implements Serializable {
}
