package bg.tues.garmin;

import java.net.URI;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Where people open this copy of Kinora. Some protections depend on it. */
@Component
public class WebAddresses {

    private static final Set<String> THIS_COMPUTER = Set.of("localhost", "127.0.0.1", "[::1]");

    private final boolean encrypted;
    private final boolean onlyThisComputer;

    public WebAddresses(@Value("${kinora.web-addresses}") Set<String> addresses) {
        this.encrypted = addresses.stream().allMatch(address -> address.startsWith("https://"));
        this.onlyThisComputer = addresses.stream()
                .allMatch(address -> THIS_COMPUTER.contains(URI.create(address).getHost()));
    }

    /** True when all addresses use HTTPS. Then the browser must never send a cookie without encryption. */
    boolean encrypted() {
        return encrypted;
    }

    /** False for a copy that other people can open over the internet. */
    boolean onlyThisComputer() {
        return onlyThisComputer;
    }
}
