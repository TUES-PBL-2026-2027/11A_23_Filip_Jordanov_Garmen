package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

/** Small files must not cost the server much memory or time. */
class UploadLimitTest {

    private final ActivityRepository repository = mock(ActivityRepository.class);
    private final ImportService service = new ImportService(repository, mock(RouteRepository.class));

    @Test
    void skippedFilesOfAZipCountToo() throws IOException {
        // 70 MB of zeros become about 70 kB.
        byte[] bomb = zip("notes.txt", new byte[ImportService.LARGEST_CONTENT + 10 * 1024 * 1024]);

        assertThat(add(bomb)).extracting(ImportService.Result::status).containsExactly(ImportService.Status.UNREADABLE);
        verifyNoInteractions(repository);
    }

    @Test
    void oneUploadHasALimitOfActivities() {
        when(repository.saveFromFile(anyLong(), any(), anyBoolean())).thenReturn(Optional.empty());
        var tracks = new StringBuilder("<gpx>");
        for (int i = 0; i <= ImportService.MOST_ACTIVITIES; i++) {
            tracks.append("""
                    <trk><type>running</type><trkseg>
                    <trkpt lat="1" lon="1"><time>2026-01-01T10:00:00Z</time></trkpt>
                    <trkpt lat="1.001" lon="1"><time>2026-01-01T10:01:00Z</time></trkpt></trkseg></trk>""");
        }

        var results = add(tracks.append("</gpx>").toString().getBytes(StandardCharsets.UTF_8));

        assertThat(results).extracting(ImportService.Result::status).containsExactly(ImportService.Status.UNREADABLE);
        verifyNoInteractions(repository);
    }

    @Test
    void aFitFileCannotHaveEndlessMessages() {
        // A record without fields takes one byte in the file.
        var data = buffer(FitMessages.MOST_MESSAGES + 100);
        data.put((byte) 0x40).put((byte) 0).put((byte) 0).putShort((short) 20).put((byte) 0);
        for (int i = 0; i <= FitMessages.MOST_MESSAGES; i++) {
            data.put((byte) 0);
        }

        assertThatThrownBy(() -> FitFile.read(fit(data))).isInstanceOf(UnreadableFileException.class)
                .hasMessageContaining("too long");
    }

    @Test
    void aFitFileCannotHaveEndlessSports() {
        var data = buffer(1000);
        data.put((byte) 0x40).put((byte) 0).put((byte) 0).putShort((short) 18).put((byte) 0);
        for (int i = 0; i <= FitFile.MOST_SESSIONS; i++) {
            data.put((byte) 0);
        }

        assertThatThrownBy(() -> FitFile.read(fit(data))).isInstanceOf(UnreadableFileException.class)
                .hasMessageContaining("too many sports");
    }

    @Test
    void aWrongFitHeaderIsAnUnreadableFile() {
        byte[] file = ExampleFiles.fit(13, 37);
        file[0] = (byte) 200;
        ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN).putInt(4, 1);

        assertThatThrownBy(() -> FitFile.read(file)).isInstanceOf(UnreadableFileException.class);
    }

    @Test
    void usualFilesStillWork() throws IOException {
        when(repository.saveFromFile(anyLong(), any(), anyBoolean())).thenReturn(Optional.empty());

        assertThat(add(zip("tour.fit", ExampleFiles.fit(13, 37))))
                .extracting(ImportService.Result::status).containsExactly(ImportService.Status.ADDED);
        verify(repository).saveFromFile(anyLong(), any(), anyBoolean());
    }

    private List<ImportService.Result> add(byte[] file) {
        return service.add(1, file, new ImportService.Answers(null, null, false), ZoneOffset.UTC);
    }

    private static byte[] zip(String name, byte[] content) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(content);
        }
        return bytes.toByteArray();
    }

    private static ByteBuffer buffer(int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static byte[] fit(ByteBuffer data) {
        int size = data.position();
        ByteBuffer file = buffer(14 + size);
        file.put((byte) 14).put((byte) 0x20).putShort((short) 2100).putInt(size).put(".FIT".getBytes()).putShort((short) 0);
        return file.put(data.array(), 0, size).array();
    }
}
