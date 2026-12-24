package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The files that a phone or a laptop needs to install Kinora. It reads them before any sign-in. Needs Docker. */
@SpringBootTest(properties = "kinora.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@AutoConfigureMockMvc
@Testcontainers
class PwaTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

    @Autowired
    MockMvc web;

    @Test
    void servesTheManifestAndItsIconsWithoutSignIn() throws Exception {
        String manifest = web.perform(get("/manifest.json"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<String>read(manifest, "$.display")).isEqualTo("standalone");
        assertThat(JsonPath.<String>read(manifest, "$.start_url")).isEqualTo("./");
        List<Map<String, String>> icons = JsonPath.read(manifest, "$.icons");
        assertThat(icons).extracting(icon -> icon.get("sizes")).contains("192x192", "512x512");
        for (var icon : icons) {
            if (icon.get("type").equals("image/png")) {
                assertPng("/" + icon.get("src"), Integer.parseInt(icon.get("sizes").split("x")[0]));
            } else {
                web.perform(get("/" + icon.get("src"))).andExpect(status().isOk())
                        .andExpect(content().contentTypeCompatibleWith(icon.get("type")));
            }
        }
    }

    @Test
    void servesTheIconsForIphoneAndBrowserTabs() throws Exception {
        assertPng("/icons/apple-touch-icon.png", 180);
        assertPng("/icons/favicon-32.png", 32);
    }

    @Test
    void everyPageCanBeInstalled() throws Exception {
        Resource[] pages = new PathMatchingResourcePatternResolver().getResources("classpath:/static/*.html");
        assertThat(pages).isNotEmpty();
        for (Resource page : pages) {
            String html = web.perform(get("/" + page.getFilename())).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).as(page.getFilename()).contains(
                    "viewport-fit=cover",
                    "<link rel=\"manifest\" href=\"manifest.json\">",
                    "<link rel=\"apple-touch-icon\" href=\"icons/apple-touch-icon.png\">",
                    "<meta name=\"apple-mobile-web-app-capable\" content=\"yes\">");
        }
    }

    private void assertPng(String path, int size) throws Exception {
        byte[] bytes = web.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andReturn().getResponse().getContentAsByteArray();
        var image = ImageIO.read(new ByteArrayInputStream(bytes));
        assertThat(image.getWidth()).as(path).isEqualTo(size);
        assertThat(image.getHeight()).as(path).isEqualTo(size);
    }
}
