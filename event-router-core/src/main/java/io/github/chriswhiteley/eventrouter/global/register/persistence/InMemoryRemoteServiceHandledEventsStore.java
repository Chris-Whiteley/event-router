package io.github.chriswhiteley.eventrouter.global.register.persistence;

import io.github.chriswhiteley.eventrouter.global.register.data.EventsHandledByRemoteServices;

import java.util.HashMap;
import java.util.Objects;

/**
 * Process-local storage for the latest event-handling capabilities advertised by
 * remote services. Data is intentionally discarded when the application stops.
 */
public class InMemoryRemoteServiceHandledEventsStore implements RemoteServiceHandledEventsStore {

    private EventsHandledByRemoteServices handledEvents = new EventsHandledByRemoteServices();

    @Override
    public synchronized EventsHandledByRemoteServices fetch() {
        return copyOf(handledEvents);
    }

    @Override
    public synchronized void save(EventsHandledByRemoteServices eventsHandledByRemoteServices) {
        handledEvents = copyOf(Objects.requireNonNull(
                eventsHandledByRemoteServices,
                "eventsHandledByRemoteServices must not be null"
        ));
    }

    private static EventsHandledByRemoteServices copyOf(EventsHandledByRemoteServices source) {
        return new EventsHandledByRemoteServices(new HashMap<>(source.handledEventsMap()));
    }
}
