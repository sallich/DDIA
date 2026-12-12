package ru.itmo.ddia.hw4.mapreduce;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class EventCsvParser {
    private static final Set<String> EVENT_TYPES = Collections.unmodifiableSet(new HashSet<>(
            Arrays.asList("view", "click", "add_to_cart", "purchase", "refund")
    ));

    private EventCsvParser() {
    }

    public static Optional<ParsedEvent> parse(String line) {
        if (line == null) {
            return Optional.empty();
        }

        String[] fields = line.split(",", -1);
        if (fields.length != 5) {
            return Optional.empty();
        }

        try {
            String eventId = fields[0];
            if (!UUID.fromString(eventId).toString().equalsIgnoreCase(eventId)) {
                return Optional.empty();
            }

            long userId = Long.parseLong(fields[1]);
            if (userId <= 0 || !EVENT_TYPES.contains(fields[2])) {
                return Optional.empty();
            }

            Instant.parse(fields[3]);

            BigDecimal amount = new BigDecimal(fields[4]);
            if (amount.signum() < 0) {
                return Optional.empty();
            }
            long amountMinor = amount.movePointRight(2).longValueExact();

            return Optional.of(new ParsedEvent(fields[2], amountMinor));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    public static final class ParsedEvent {
        private final String type;
        private final long amountMinor;

        public ParsedEvent(String type, long amountMinor) {
            this.type = type;
            this.amountMinor = amountMinor;
        }

        public String type() {
            return type;
        }

        public long amountMinor() {
            return amountMinor;
        }
    }
}