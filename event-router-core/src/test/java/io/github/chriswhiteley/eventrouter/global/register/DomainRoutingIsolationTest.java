package io.github.chriswhiteley.eventrouter.global.register;

import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.eventrouter.global.register.data.*;
import io.github.chriswhiteley.eventrouter.global.register.persistence.InMemoryRemoteServiceHandledEventsStore;
import io.github.chriswhiteley.messaging.ClosableConsumer;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class DomainRoutingIsolationTest {
    private static final String REQUESTED = "graphql.capabilities.requested.v1";
    private static final String ADVERTISED = "graphql.capabilities.advertised.v1";

    @Test void restoredRoutesExcludeSiblingsForRequestsAndAdvertisements() {
        var store = new InMemoryRemoteServiceHandledEventsStore();
        var registrations = new EventsHandledByRemoteServices();
        for (var domain : List.of("commerce", "commerce.uk", "commerce.uk.london", "commerce.us")) {
            registrations.put(new EventsHandledByService(domain, domain, Set.of(REQUESTED, ADVERTISED)));
        }
        store.save(registrations);
        var handlers = new EventHandlers(endpoint -> { throw new AssertionError(); });
        var sent = new ArrayList<RemoteServiceEvent>();
        var registrar = new HandlersRegistrar(handlers, new QueueConsumer(), store,
                "uk-client", "commerce.uk", sent::add);
        try {
            registrar.init();
            var dispatcher = new EventDispatcher(handlers);
            for (var eventName : List.of(REQUESTED, ADVERTISED)) {
                sent.clear();
                dispatcher.dispatchEvent(new NamedEvent(eventName));
                assertEquals(Set.of("commerce", "commerce.uk", "commerce.uk.london"),
                        sent.stream().map(RemoteServiceEvent::getRemoteServiceId).collect(java.util.stream.Collectors.toSet()));
                // Explicit destinations must not resurrect a sibling route excluded by registration.
                sent.clear();
                dispatcher.dispatchEvent(new NamedEvent(eventName, Set.of("commerce.us")));
                assertTrue(sent.isEmpty());
            }
        } finally { registrar.stop(); }
    }

    @Test void liveDiscoveryExcludesSiblingRoutesBeforeDispatch() throws Exception {
        var processed = new CountDownLatch(1);
        var registrations = new EventsHandledByRemoteServices();
        var store = new InMemoryRemoteServiceHandledEventsStore() {
            @Override public void save(EventsHandledByRemoteServices data) {
                super.save(data);
                if (data.handledEventsMap().size() == 3) processed.countDown();
            }
        };
        store.save(registrations);
        var consumer = new QueueConsumer();
        for (var domain : List.of("commerce", "commerce.uk", "commerce.us")) {
            consumer.pending.add(new EventsHandledByService(domain, domain, Set.of(REQUESTED, ADVERTISED)));
        }
        var handlers = new EventHandlers(endpoint -> { throw new AssertionError(); });
        var sent = new ArrayList<RemoteServiceEvent>();
        var registrar = new HandlersRegistrar(handlers, consumer, store, "uk-client", "commerce.uk", sent::add);
        try {
            registrar.init();
            assertTrue(processed.await(2, TimeUnit.SECONDS));
            var dispatcher = new EventDispatcher(handlers);
            for (var eventName : List.of(REQUESTED, ADVERTISED)) {
                sent.clear();
                dispatcher.dispatchEvent(new NamedEvent(eventName));
                assertEquals(Set.of("commerce", "commerce.uk"), sent.stream()
                        .map(RemoteServiceEvent::getRemoteServiceId).collect(java.util.stream.Collectors.toSet()));
            }
        } finally { registrar.stop(); }
    }

    private static final class QueueConsumer implements ClosableConsumer<EventsHandledByService> {
        final BlockingQueue<EventsHandledByService> pending = new LinkedBlockingQueue<>();
        public Optional<EventsHandledByService> consume(Duration timeout) {
            try { return Optional.ofNullable(pending.poll(timeout.toMillis(), TimeUnit.MILLISECONDS)); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return Optional.empty(); }
        }
        public void close() {}
    }
}
