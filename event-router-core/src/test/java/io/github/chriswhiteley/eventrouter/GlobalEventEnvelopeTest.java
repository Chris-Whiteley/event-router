package io.github.chriswhiteley.eventrouter;

import com.fasterxml.jackson.core.type.TypeReference;
import io.github.chriswhiteley.eventrouter.global.GlobalHandler;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class GlobalEventEnvelopeTest {
    @Test void senderIdDomainAndPayloadSurviveWireRoundTrip() throws Exception {
        var local = new Event<>("TEST", Map.of("value", "hello"));
        var sent = GlobalEvent.toGlobalEvent(local, "customers-uk", "commerce.uk");
        var received = (GlobalEvent<Map<String, String>>) NamedEvent.decode(sent.encode());
        assertNotNull(received);
        assertEquals("customers-uk", received.getFromServiceId());
        assertEquals("commerce.uk", received.getFromDomain());
        assertEquals(Map.of("value", "hello"), received.getSource(new TypeReference<>() {}));
        assertTrue(sent.encode().contains("\"fdm\":\"commerce.uk\""));
    }

    @Test void legacyEnvelopeWithoutDomainStillDecodes() {
        var received = (GlobalEvent<?>) NamedEvent.decode("{\"nm\":\"TEST\",\"frm\":\"old-service\"}");
        assertNotNull(received);
        assertEquals("old-service", received.getFromServiceId());
        assertNull(received.getFromDomain());
    }

    @Test void legacyConversionStillWorksWithoutInventingADomain() throws Exception {
        var sent = GlobalEvent.toGlobalEvent(new NamedEvent("TEST"), "old-service");
        assertNull(sent.getFromDomain());
        assertFalse(sent.encode().contains("fdm"));
    }

    @Test void currentHopIdentityOverridesForwardedIdentity() {
        var original = GlobalEvent.globalBuilder().name("TEST")
                .fromServiceId("original").fromDomain("commerce.uk").build();
        var forwarded = GlobalEvent.toGlobalEvent(original, "relay", "commerce");
        assertEquals("relay", forwarded.getFromServiceId());
        assertEquals("commerce", forwarded.getFromDomain());
    }

    @Test void globalHandlerUsesConfiguredSenderDomainNotDestinationOrContext() throws Exception {
        var published = new ArrayList<RemoteServiceEvent>();
        var handler = GlobalHandler.builder().fromServiceId("client").fromDomain("commerce")
                .toServiceId("uk").remoteServicesDomain("commerce.uk").publisher(published::add).build();
        handler.handle(NamedEvent.namedBuilder().name("TEST").domainInContext("commerce.uk").build());
        assertEquals(1, published.size());
        var event = (GlobalEvent<?>) NamedEvent.decode(published.getFirst().getEvent().encode());
        assertEquals("commerce", event.getFromDomain());
        assertEquals("client", event.getFromServiceId());
    }

    @Test void restoredRegistrationsSupplyConfiguredSenderDomain() throws Exception {
        // Restoring saved routes must populate the configured sender domain too.
        var handlers = new EventHandlers(endpoint -> { throw new AssertionError(); });
        var store = new io.github.chriswhiteley.eventrouter.global.register.persistence.InMemoryRemoteServiceHandledEventsStore();
        var data = new io.github.chriswhiteley.eventrouter.global.register.data.EventsHandledByRemoteServices();
        data.put(new io.github.chriswhiteley.eventrouter.global.register.data.EventsHandledByService(
                "uk", "commerce.uk", Set.of("TEST")));
        store.save(data);
        var published = new ArrayList<RemoteServiceEvent>();
        var consumer = new io.github.chriswhiteley.messaging.ClosableConsumer<io.github.chriswhiteley.eventrouter.global.register.data.EventsHandledByService>() {
            public java.util.Optional<io.github.chriswhiteley.eventrouter.global.register.data.EventsHandledByService> consume(java.time.Duration timeout) {
                try { Thread.sleep(10); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                return java.util.Optional.empty();
            }
            public void close() {}
        };
        var registrar = new io.github.chriswhiteley.eventrouter.global.register.HandlersRegistrar(
                handlers, consumer, store, "client", "commerce", published::add);
        try {
            registrar.init();
            new EventDispatcher(handlers).dispatchEvent(new NamedEvent("TEST"));
            assertEquals("commerce", ((GlobalEvent<?>) published.getFirst().getEvent()).getFromDomain());
        } finally { registrar.stop(); }
    }
    @Test void newlyDiscoveredRoutesSupplyConfiguredSenderDomain() throws Exception {
        var added = new java.util.concurrent.CountDownLatch(1);
        var handlers = new EventHandlers(endpoint -> { throw new AssertionError(); }) {
            @Override public void add(String name, Handler handler) {
                super.add(name, handler);
                added.countDown();
            }
        };
        var pending = new java.util.concurrent.LinkedBlockingQueue<io.github.chriswhiteley.eventrouter.global.register.data.EventsHandledByService>();
        pending.add(new io.github.chriswhiteley.eventrouter.global.register.data.EventsHandledByService(
                "uk", "commerce.uk", Set.of("TEST")));
        var consumer = new io.github.chriswhiteley.messaging.ClosableConsumer<io.github.chriswhiteley.eventrouter.global.register.data.EventsHandledByService>() {
            public java.util.Optional<io.github.chriswhiteley.eventrouter.global.register.data.EventsHandledByService> consume(java.time.Duration timeout) {
                try { return java.util.Optional.ofNullable(pending.poll(timeout.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return java.util.Optional.empty(); }
            }
            public void close() {}
        };
        var published = new ArrayList<RemoteServiceEvent>();
        var registrar = new io.github.chriswhiteley.eventrouter.global.register.HandlersRegistrar(handlers, consumer,
                new io.github.chriswhiteley.eventrouter.global.register.persistence.InMemoryRemoteServiceHandledEventsStore(),
                "client", "commerce", published::add);
        try {
            registrar.init();
            assertTrue(added.await(2, java.util.concurrent.TimeUnit.SECONDS));
            new EventDispatcher(handlers).dispatchEvent(new NamedEvent("TEST"));
            assertEquals("commerce", ((GlobalEvent<?>) published.getFirst().getEvent()).getFromDomain());
        } finally { registrar.stop(); }
    }

}
