package bg.tues.garmin;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Saves the Garmin API key in the private .env file. Other lines stay the same. */
@Component
public class ApiKeyFile {

    private static final String PREFIX = "GARMIN_API_KEY=";

    private final Path file;

    public ApiKeyFile(@Value("${garmin.key-file}") Path file) {
        this.file = file.toAbsolutePath();
    }

    public void save(String apiKey) {
        try {
            List<String> lines = Files.exists(file)
                    ? new ArrayList<>(Files.readAllLines(file))
                    : new ArrayList<>();
            lines.removeIf(line -> line.startsWith(PREFIX));
            lines.add(PREFIX + apiKey);

            // Write a new file first, so an error cannot damage the old one.
            // Only the current user can read a temporary file on Linux and macOS.
            Path temporary = Files.createTempFile(file.getParent(), ".env.", ".tmp");
            try {
                Files.write(temporary, lines);
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not save the Garmin API key", e);
        }
    }
}
