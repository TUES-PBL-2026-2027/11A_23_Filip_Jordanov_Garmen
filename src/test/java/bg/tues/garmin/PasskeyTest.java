package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.PublicKeyCredentialCreationOptions;
import com.webauthn4j.data.PublicKeyCredentialRequestOptions;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.test.EmulatorUtil;
import com.webauthn4j.test.authenticator.webauthn.PackedAuthenticator;
import com.webauthn4j.test.client.ClientPlatform;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.webauthn.api.AuthenticatorAttachment;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Adds passkeys and signs in with them. A simulated device signs the challenges. Needs Docker. */
@SpringBootTest(properties = "kinora.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@AutoConfigureMockMvc
@Testcontainers
class PasskeyTest {

    private static final String PASSWORD = "{\"password\": \"long enough\"}";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

    @Autowired
    MockMvc web;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AccountRepository accounts;

    @Autowired
    PasswordEncoder passwords;

    private final ObjectConverter converter = new ObjectConverter();
    private final ClientPlatform device = device("http://localhost:8080");
    private Browser anna;

    @BeforeEach
    void prepare() throws Exception {
        jdbc.update("DELETE FROM users");
        anna = signedIn("anna@example.com");
    }

    @Test
    void signsInWithoutPassword() throws Exception {
        add(anna, device);
        anna.read("/api/passkeys").andExpect(jsonPath("$.length()").value(1));
        var newBrowser = new Browser(web);

        newBrowser.send("/api/signin/passkey", answerSignIn(newBrowser, device)).andExpect(status().isNoContent());

        newBrowser.read("/api/profile").andExpect(jsonPath("$.email").value("anna@example.com"));
    }

    @Test
    void signInGetsNewSessionId() throws Exception {
        add(anna, device);
        var browser = new Browser(web);
        String answer = answerSignIn(browser, device);
        String before = browser.sessionId();

        browser.send("/api/signin/passkey", answer);

        assertThat(browser.sessionId()).isNotEqualTo(before);
    }

    @Test
    void anAnswerWorksOnlyOnceAndOnlyForItsChallenge() throws Exception {
        add(anna, device);
        var browser = new Browser(web);
        String answer = answerSignIn(browser, device);
        browser.send("/api/signin/passkey", answer).andExpect(status().isNoContent());
        browser.send("/api/signin/passkey", answer).andExpect(status().isUnauthorized());

        var thief = new Browser(web);
        thief.send("/api/signin/passkey/options", "");
        thief.send("/api/signin/passkey", answer).andExpect(status().isUnauthorized());
        thief.read("/api/profile").andExpect(status().isUnauthorized());
    }

    @Test
    void anotherWebsiteCannotUseThePasskey() throws Exception {
        add(anna, device);
        device.setOrigin(new Origin("https://kinora.example.com"));
        var browser = new Browser(web);

        browser.send("/api/signin/passkey", answerSignIn(browser, device)).andExpect(status().isUnauthorized());
        anna.send("/api/passkeys", answerAdding(anna, device("https://kinora.example.com")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void wrongAnswersAreNotServerErrors() throws Exception {
        var browser = new Browser(web);
        browser.send("/api/signin/passkey/options", "");
        browser.send("/api/signin/passkey", "{\"id\": \"AAAA\", \"rawId\": \"AAAA\", \"type\": \"public-key\", \"response\": {}}")
                .andExpect(status().is4xxClientError());
        browser.send("/api/signin/passkey", "{}").andExpect(status().is4xxClientError());
        anna.send("/api/protection/confirm", PASSWORD);
        anna.send("/api/passkeys/options", "");
        anna.send("/api/passkeys", "{}").andExpect(status().is4xxClientError());
    }

    @Test
    void everybodyManagesOnlyTheirOwnPasskeys() throws Exception {
        add(anna, device);
        String id = jdbc.queryForObject("SELECT credential_id FROM user_credentials", String.class);
        var boris = signedIn("boris@example.com");

        boris.read("/api/passkeys").andExpect(jsonPath("$.length()").value(0));
        boris.remove("/api/passkeys/" + id).andExpect(status().isNotFound());
        new Browser(web).read("/api/passkeys").andExpect(status().isUnauthorized());
        new Browser(web).send("/api/passkeys/options", "").andExpect(status().isUnauthorized());

        anna.remove("/api/passkeys/" + id).andExpect(status().isNoContent());
        var browser = new Browser(web);
        browser.send("/api/signin/passkey", answerSignIn(browser, device)).andExpect(status().isUnauthorized());
    }

    @Test
    void aPasskeyDoesNotGoToTheNextPersonInTheSameBrowser() throws Exception {
        String answer = answerAdding(anna, device);
        signedIn("boris@example.com");
        anna.send("/api/signin", "{\"email\": \"boris@example.com\", \"password\": \"long enough\"}");

        anna.send("/api/passkeys", answer).andExpect(status().isBadRequest());
    }

    @Test
    void addingAPasskeyNeedsThePassword() throws Exception {
        anna.send("/api/passkeys/options", "").andExpect(status().isForbidden());
        anna.send("/api/protection/confirm", "{\"password\": \"wrong password\"}")
                .andExpect(jsonPath("$.result").value("WRONG"));
        anna.send("/api/passkeys/options", "").andExpect(status().isForbidden());

        add(anna, device);
    }

    @Test
    void aPasskeyReplacesAForgottenPassword() throws Exception {
        add(anna, device);
        var browser = new Browser(web);
        browser.send("/api/signin/passkey", answerSignIn(browser, device)).andExpect(status().isNoContent());
        browser.read("/api/protection").andExpect(jsonPath("$.needsPassword").value(false));

        browser.send("/api/protection/password", "{\"newPassword\": \"new password\"}")
                .andExpect(jsonPath("$.result").value("DONE"));

        new Browser(web).send("/api/signin", "{\"email\": \"anna@example.com\", \"password\": \"new password\"}")
                .andExpect(status().isNoContent());
        anna.read("/api/profile").andExpect(status().isUnauthorized());
    }

    @Test
    void namesTheDevice() {
        assertThat(PasskeyService.name(AuthenticatorAttachment.PLATFORM, "Mozilla/5.0 (iPhone; CPU iPhone OS)")).isEqualTo("iPhone");
        assertThat(PasskeyService.name(null, "Mozilla/5.0 (Linux; Android 16)")).isEqualTo("Android");
        assertThat(PasskeyService.name(AuthenticatorAttachment.CROSS_PLATFORM, "Linux")).isEqualTo("Phone or security key");
        assertThat(PasskeyService.name(null, null)).isEqualTo("Device");
    }

    private Browser signedIn(String email) throws Exception {
        accounts.create(email, "Test", passwords.encode("long enough"));
        var browser = new Browser(web);
        browser.send("/api/signin", "{\"email\": \"" + email + "\", \"password\": \"long enough\"}")
                .andExpect(status().isNoContent());
        return browser;
    }

    private static ClientPlatform device(String address) {
        ClientPlatform device = EmulatorUtil.createClientPlatform(new PackedAuthenticator());
        device.setOrigin(new Origin(address));
        return device;
    }

    private void add(Browser browser, ClientPlatform device) throws Exception {
        browser.send("/api/passkeys", answerAdding(browser, device)).andExpect(status().isNoContent());
    }

    private String answerAdding(Browser browser, ClientPlatform device) throws Exception {
        browser.send("/api/protection/confirm", PASSWORD).andExpect(jsonPath("$.result").value("DONE"));
        String options = text(browser, "/api/passkeys/options");
        var answer = device.create(converter.getJsonConverter().readValue(options, PublicKeyCredentialCreationOptions.class));
        return """
                {"id": "%1$s", "rawId": "%1$s", "type": "public-key", "clientExtensionResults": {},
                 "response": {"clientDataJSON": "%2$s", "attestationObject": "%3$s", "transports": ["internal"]}}
                """.formatted(base64(answer.getRawId()), base64(answer.getResponse().getClientDataJSON()),
                base64(answer.getResponse().getAttestationObject()));
    }

    private String answerSignIn(Browser browser, ClientPlatform device) throws Exception {
        String options = text(browser, "/api/signin/passkey/options");
        var answer = device.get(converter.getJsonConverter().readValue(options, PublicKeyCredentialRequestOptions.class));
        var response = answer.getResponse();
        return """
                {"id": "%1$s", "rawId": "%1$s", "type": "public-key", "clientExtensionResults": {},
                 "response": {"clientDataJSON": "%2$s", "authenticatorData": "%3$s", "signature": "%4$s"}}
                """.formatted(base64(answer.getRawId()), base64(response.getClientDataJSON()),
                base64(response.getAuthenticatorData()), base64(response.getSignature()));
    }

    private static String text(Browser browser, String path) throws Exception {
        return browser.send(path, "").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static String base64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
