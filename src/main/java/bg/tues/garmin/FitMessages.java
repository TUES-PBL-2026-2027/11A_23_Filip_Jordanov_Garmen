package bg.tues.garmin;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the messages of a FIT file, the binary format of Garmin and many other watches.
 * A definition message says which fields follow, and each data message has only the values.
 */
final class FitMessages {

    static final int TIMESTAMP = 253;

    /** A message can be one byte in the file but much more in memory. 200 000 are 55 hours, one each second. */
    static final int MOST_MESSAGES = 200_000;
    static final int MOST_VALUES = 3_000_000;

    private static final int COMPRESSED_TIME = 0x80;
    private static final int DEFINITION = 0x40;
    private static final int DEVELOPER_FIELDS = 0x20;

    private final ByteBuffer data;
    private final Set<Integer> wanted;
    private final Definition[] definitions = new Definition[16];
    private final Map<Integer, List<Message>> messages = new HashMap<>();
    private long lastTime;
    private int keptMessages;
    private int keptValues;

    private FitMessages(ByteBuffer data, Set<Integer> wanted) {
        this.data = data;
        this.wanted = wanted;
    }

    /** One message. The keys are the field numbers of the FIT profile. */
    record Message(Map<Integer, Long> values) {

        /** Returns the first field that has a value. Watches write some values in an old and in a new field. */
        Double number(double scale, int... fields) {
            for (int field : fields) {
                Long value = values.get(field);
                if (value != null) {
                    return value / scale;
                }
            }
            return null;
        }

        /** Heights start 500 m below the sea, so they are never negative in the file. */
        Double height(int... fields) {
            Double value = number(5, fields);
            return value == null ? null : value - 500;
        }

        int whole(int field) {
            return values.getOrDefault(field, 0L).intValue();
        }
    }

    private record Field(int number, int size, int type) {
    }

    private record Definition(int message, ByteOrder order, List<Field> fields, int developerBytes) {
    }

    static boolean isFit(byte[] content) {
        return content.length >= 14
                && new String(content, 8, 4, StandardCharsets.US_ASCII).equals(".FIT");
    }

    /** @param wanted the message numbers to keep */
    static FitMessages read(byte[] content, Set<Integer> wanted) {
        ByteBuffer buffer = ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN);
        int header = Byte.toUnsignedInt(buffer.get(0));
        long end = header + Integer.toUnsignedLong(buffer.getInt(4));
        if (header > end || end > content.length) {
            throw new UnreadableFileException("The FIT file is not complete");
        }
        var messages = new FitMessages(buffer.position(header).limit((int) end), wanted);
        try {
            while (messages.data.hasRemaining()) {
                messages.readNext();
            }
        } catch (BufferUnderflowException | IllegalArgumentException e) {
            throw new UnreadableFileException("The FIT file is damaged", e);
        }
        return messages;
    }

    List<Message> of(int message) {
        return messages.getOrDefault(message, List.of());
    }

    private void readNext() {
        int header = unsignedByte();
        if ((header & COMPRESSED_TIME) != 0) {
            // The header has the last five bits of the time.
            lastTime += ((header & 0x1F) - lastTime) & 0x1F;
            readValues(definitions[header >> 5 & 0x3], true);
        } else if ((header & DEFINITION) != 0) {
            definitions[header & 0xF] = readDefinition((header & DEVELOPER_FIELDS) != 0);
        } else {
            readValues(definitions[header & 0xF], false);
        }
    }

    private Definition readDefinition(boolean hasDeveloperFields) {
        data.get(); // reserved
        ByteOrder order = data.get() == 1 ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
        int message = Short.toUnsignedInt(data.order(order).getShort());
        List<Field> fields = new ArrayList<>();
        for (int left = unsignedByte(); left > 0; left--) {
            fields.add(new Field(unsignedByte(), unsignedByte(), unsignedByte()));
        }
        int developerBytes = 0;
        for (int left = hasDeveloperFields ? unsignedByte() : 0; left > 0; left--) {
            data.get();
            developerBytes += unsignedByte();
            data.get();
        }
        return new Definition(message, order, fields, developerBytes);
    }

    private void readValues(Definition definition, boolean hasCompressedTime) {
        if (definition == null) {
            throw new UnreadableFileException("The FIT file has values without a definition");
        }
        data.order(definition.order());
        boolean keep = wanted.contains(definition.message());
        Map<Integer, Long> values = keep ? new HashMap<>() : Map.of();
        for (Field field : definition.fields()) {
            int next = data.position() + field.size();
            Long value = keep || field.number() == TIMESTAMP ? value(field) : null;
            data.position(next);
            if (field.number() == TIMESTAMP && value != null) {
                lastTime = value;
            }
            if (keep && value != null) {
                values.put(field.number(), value);
            }
        }
        data.position(data.position() + definition.developerBytes());
        if (keep) {
            if (hasCompressedTime) {
                values.put(TIMESTAMP, lastTime);
            }
            keptValues += values.size();
            if (++keptMessages > MOST_MESSAGES || keptValues > MOST_VALUES) {
                throw new UnreadableFileException("The FIT file is too long");
            }
            messages.computeIfAbsent(definition.message(), number -> new ArrayList<>()).add(new Message(values));
        }
    }

    /** Returns null for an empty value, a text, a decimal number, and a list. The app does not need them. */
    private Long value(Field field) {
        return switch (field.type()) {
            case 0x00, 0x02 -> field.size() == 1 ? known(unsignedByte(), 0xFF) : null;
            case 0x01 -> field.size() == 1 ? known(data.get(), Byte.MAX_VALUE) : null;
            case 0x83 -> field.size() == 2 ? known(data.getShort(), Short.MAX_VALUE) : null;
            case 0x84 -> field.size() == 2 ? known(Short.toUnsignedLong(data.getShort()), 0xFFFF) : null;
            case 0x85 -> field.size() == 4 ? known(data.getInt(), Integer.MAX_VALUE) : null;
            case 0x86 -> field.size() == 4 ? known(Integer.toUnsignedLong(data.getInt()), 0xFFFFFFFFL) : null;
            default -> null;
        };
    }

    private static Long known(long value, long empty) {
        return value == empty ? null : value;
    }

    private int unsignedByte() {
        return Byte.toUnsignedInt(data.get());
    }
}
