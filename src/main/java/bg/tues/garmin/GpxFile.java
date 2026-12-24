package bg.tues.garmin;

import bg.tues.garmin.FileActivity.Totals;
import bg.tues.garmin.Track.Point;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/** Reads GPX, an XML format with recorded points. Almost every app and watch can write it. */
final class GpxFile {

    private final XMLStreamReader xml;
    private final List<FileActivity> activities = new ArrayList<>();

    private GpxFile(XMLStreamReader xml) {
        this.xml = xml;
    }

    /** Returns one activity per track. A track without times is a plan, not an activity, so it is missing. */
    static List<FileActivity> read(byte[] content) {
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        // A harmful file could use these to read other files on the server.
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        try {
            var file = new GpxFile(factory.createXMLStreamReader(new ByteArrayInputStream(content)));
            file.readTracks();
            return file.activities;
        } catch (XMLStreamException e) {
            throw new UnreadableFileException("This is not a correct GPX file", e);
        }
    }

    private void readTracks() throws XMLStreamException {
        boolean isGpx = false;
        while (xml.hasNext()) {
            if (xml.next() == XMLStreamConstants.START_ELEMENT) {
                isGpx |= xml.getLocalName().equals("gpx");
                if (isGpx && xml.getLocalName().equals("trk")) {
                    readTrack();
                }
            }
        }
        if (!isGpx) {
            throw new UnreadableFileException("This XML file is not GPX");
        }
    }

    private void readTrack() throws XMLStreamException {
        String name = null;
        String type = null;
        List<Point> points = new ArrayList<>();
        boolean startsPart = false;
        while (nextInside("trk")) {
            switch (xml.getLocalName()) {
                case "name" -> name = xml.getElementText();
                case "type" -> type = xml.getElementText();
                case "link", "extensions" -> skip(xml.getLocalName()); // a link has its own type
                case "trkseg" -> startsPart = !points.isEmpty();
                case "trkpt" -> {
                    Point point = readPoint(startsPart);
                    if (point != null && (points.isEmpty() || !point.time().isBefore(points.getLast().time()))) {
                        points.add(point);
                        startsPart = false;
                    }
                }
                default -> { }
            }
        }
        if (points.size() > 1) {
            var track = new Track(List.copyOf(points));
            activities.add(new FileActivity(name, ActivityTypes.ofText(type), track.start(), null, Totals.NONE,
                    List.of(), track));
        }
    }

    /** Returns null for a point without a time or a real place. */
    private Point readPoint(boolean startsPart) throws XMLStreamException {
        Double latitude = number(xml.getAttributeValue(null, "lat"));
        Double longitude = number(xml.getAttributeValue(null, "lon"));
        Double height = null;
        Double heartRate = null;
        Instant time = null;
        while (nextInside("trkpt")) {
            switch (xml.getLocalName()) {
                case "ele" -> height = number(xml.getElementText());
                case "time" -> time = time(xml.getElementText());
                case "hr" -> heartRate = number(xml.getElementText());
                default -> { }
            }
        }
        boolean isPlace = latitude != null && longitude != null && Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180;
        return time == null || !isPlace ? null
                : new Point(time, latitude, longitude, height, heartRate, startsPart);
    }

    /** Goes to the next element inside the given one. Returns false at its end. */
    private boolean nextInside(String parent) throws XMLStreamException {
        while (xml.hasNext()) {
            int event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                return true;
            }
            if (event == XMLStreamConstants.END_ELEMENT && xml.getLocalName().equals(parent)) {
                return false;
            }
        }
        return false;
    }

    private void skip(String element) throws XMLStreamException {
        while (nextInside(element)) {
            // The app does not need these values.
        }
    }

    private static Double number(String text) {
        try {
            double value = text == null ? Double.NaN : Double.parseDouble(text.strip());
            return Double.isFinite(value) ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** GPX times are in UTC. Some apps forget to write the Z. */
    private static Instant time(String text) {
        try {
            return OffsetDateTime.parse(text.strip()).toInstant();
        } catch (DateTimeParseException e) {
            try {
                return LocalDateTime.parse(text.strip()).toInstant(ZoneOffset.UTC);
            } catch (DateTimeParseException again) {
                return null;
            }
        }
    }
}
