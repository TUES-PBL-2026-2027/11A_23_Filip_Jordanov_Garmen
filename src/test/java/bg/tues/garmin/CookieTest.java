package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The cookies of a copy with a public HTTPS address. It uses a real connection, because the CSRF helper of MockMvc
 * replaces the tokens of the app. Needs Docker.
 */
@SpringBootTest(properties = {"kinora.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "kinora.web-addresses=https://kinora.example"}, webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers
class CookieTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

    @LocalServerPort
    int port;

    @Autowired
    AccountRepository accounts;

    @Autowired
    PasswordEncoder passwords;

    @Test
    void cookiesGoOnlyOverHttps() throws Exception {
        accounts.create("anna@example.com", "Anna", passwords.encode("long enough"));
        var http = HttpClient.newHttpClient();
        var server = "http://127.0.0.1:" + port;

        var first = http.send(HttpRequest.newBuilder(URI.create(server + "/api/signup/options")).build(),
                HttpResponse.BodyHandlers.discarding());
        String token = cookie(first, "XSRF-TOKEN");
        var signIn = http.send(HttpRequest.newBuilder(URI.create(server + "/api/signin"))
                .header("Content-Type", "application/json")
                .header("Cookie", token.split(";")[0])
                .header("X-XSRF-TOKEN", token.split(";")[0].substring("XSRF-TOKEN=".length()))
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"email\": \"anna@example.com\", \"password\": \"long enough\"}"))
                .build(), HttpResponse.BodyHandlers.discarding());

        assertThat(signIn.statusCode()).isEqualTo(204);
        assertThat(token).contains("Secure");
        assertThat(cookie(signIn, "SESSION")).contains("Secure", "HttpOnly", "SameSite=Strict");
    }

    private static String cookie(HttpResponse<?> response, String name) {
        return response.headers().allValues("Set-Cookie").stream()
                .filter(value -> value.startsWith(name + "=")).findFirst().orElseThrow();
    }
}
