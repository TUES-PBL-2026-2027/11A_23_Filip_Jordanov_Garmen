package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SecurityTest {

    private static final int RECORD = 20;

    /** A FIT file with one definition without fields, and then one byte for each value. */
    private static byte[] emptyValues(int count) {
        byte[] definition = {0x40, 0, 0, RECORD, 0, 0};
        var file = ByteBuffer.allocate(12 + definition.length + count + 2).order(ByteOrder.LITTLE_ENDIAN);
        file.put((byte) 12).put((byte) 16).putShort((short) 0).putInt(definition.length + count)
                .put(".FIT".getBytes(StandardCharsets.US_ASCII)).put(definition);
        return file.array();
    }

    @Test
    void refusesAFitFileThatWouldFillTheMemory() {
        assertThat(FitMessages.read(emptyValues(1000), Set.of(RECORD)).of(RECORD)).hasSize(1000);
        assertThatThrownBy(() -> FitMessages.read(emptyValues(FitMessages.MOST_KEPT + 1), Set.of(RECORD)))
                .isInstanceOf(UnreadableFileException.class);
    }

    @Test
    void nginxSendsTheSameContentRuleAsTheApp() throws IOException {
        assertThat(Files.readString(Path.of("docker/frontend/nginx.conf"))).contains(SecurityConfig.CONTENT_POLICY);
    }

    /** The content rule blocks a script inside a page. */
    @Test
    void noPageHasAScriptInside() throws IOException {
        try (var pages = Files.newDirectoryStream(Path.of("src/main/resources/static"), "*.html")) {
            for (Path page : pages) {
                assertThat(Files.readString(page)).as(page.toString())
                        .doesNotContainPattern("<script(?![^>]*\\ssrc=)").doesNotContainPattern("\\son[a-z]+=\"");
            }
        }
    }
}
