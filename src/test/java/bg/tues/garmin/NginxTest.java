package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.MountableFile;

/** Runs the real nginx.conf in front of a stand-in backend, which answers 200 to everything. Needs Docker. */
@Testcontainers
class NginxTest {

    private static final String IMAGE = "nginx:1.30-alpine";
    private static final String STAND_IN = """
            events {}
            http { server { listen 8080; client_max_body_size 30m; location / { return 200; } } }
            """;

    static Network network = Network.newNetwork();

    @Container
    static GenericContainer<?> backend = new GenericContainer<>(IMAGE)
            .withCopyToContainer(Transferable.of(STAND_IN), "/etc/nginx/nginx.conf")
            .withNetwork(network)
            .withNetworkAliases("backend");

    @Container
    static GenericContainer<?> nginx = new GenericContainer<>(IMAGE)
            .withCopyFileToContainer(MountableFile.forHostPath("docker/frontend/nginx.conf"), "/etc/nginx/nginx.conf")
            .withCopyFileToContainer(MountableFile.forHostPath("src/main/resources/static"), "/usr/share/nginx/html")
            .withNetwork(network)
            .dependsOn(backend)
            .withExposedPorts(8080)
            .waitingFor(Wait.forHttp("/healthz"));

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void pagesHaveTheProtectiveHeaders() throws Exception {
        var page = send("/index.html", 0).headers();

        assertThat(page.firstValue("Content-Security-Policy")).contains(SecurityConfig.CONTENT_POLICY);
        assertThat(page.firstValue("X-Frame-Options")).contains("DENY");
        assertThat(page.firstValue("Strict-Transport-Security")).isPresent();
        assertThat(page.firstValue("Referrer-Policy")).isPresent();
    }

    @Test
    void onlyImportsCanBeLarge() throws Exception {
        assertThat(send("/api/gear", 300_000).statusCode()).isEqualTo(413);
        assertThat(send("/api/import", 300_000).statusCode()).isEqualTo(200);
    }

    @Test
    void oneAddressCannotTryToSignInWithoutEnd() throws Exception {
        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            statuses.add(send(i % 2 == 0 ? "/api/signin" : "/api/signup/key", 2).statusCode());
        }

        assertThat(statuses).contains(429);
        assertThat(statuses.subList(0, 20)).doesNotContain(429);
        assertThat(send("/api/profile", 0).statusCode()).isEqualTo(200);
    }

    /** Behind a proxy that adds HTTPS, each visitor has an own limit, not one limit for all. */
    @Test
    void behindAProxyEachVisitorHasAnOwnLimit() throws Exception {
        List<Integer> first = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            first.add(signIn("203.0.113.1"));
        }

        assertThat(first).contains(429);
        assertThat(signIn("203.0.113.2")).isEqualTo(200);
    }

    private int signIn(String visitor) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(address("/api/signin")).header("X-Forwarded-For", visitor);
        return http.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static URI address(String path) {
        return URI.create("http://" + nginx.getHost() + ":" + nginx.getMappedPort(8080) + path);
    }

    private HttpResponse<Void> send(String path, int bytes) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(address(path));
        if (bytes > 0) {
            request.POST(HttpRequest.BodyPublishers.ofByteArray(new byte[bytes]));
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.discarding());
    }
}
