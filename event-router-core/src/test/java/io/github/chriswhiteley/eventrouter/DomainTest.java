package io.github.chriswhiteley.eventrouter;

import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class DomainTest {
    @Test void containsIsDirectionalAndSegmentAware() {
        var commerce = new Domain("commerce");
        var us = new Domain("commerce.us");
        assertTrue(commerce.contains(us));
        assertTrue(us.contains(us));
        assertTrue(us.contains(new Domain("commerce.us.texas")));
        assertFalse(us.contains(commerce));
        assertFalse(us.contains(new Domain("commerce.uk")));
        assertFalse(us.contains(new Domain("commerce.usa")));
    }

    @Test void sameBranchIncludesAncestorsButExcludesSiblings() {
        var commerce = new Domain("commerce");
        var uk = new Domain("commerce.uk");
        assertTrue(commerce.isInSameBranch(uk));
        assertTrue(uk.isInSameBranch(commerce));
        assertTrue(uk.isInSameBranch(uk));
        assertFalse(uk.isInSameBranch(new Domain("commerce.us")));
    }

    @Test void validatesNewNamesAndPreservesCase() {
        for (String name : new String[]{"", " ", ".commerce", "commerce.", "commerce..us", "commerce/us"}) {
            assertThrows(IllegalArgumentException.class, () -> new Domain(name));
        }
        assertThrows(NullPointerException.class, () -> new Domain(null));
        assertEquals("commerce.us-1_east", new Domain("commerce.us-1_east").value());
        assertFalse(new Domain("Commerce").contains(new Domain("commerce.us")));
        assertEquals(new Domain("commerce"), new Domain("commerce"));
    }

    @Test void legacyStringApiRetainsExistingBehaviour() {
        assertFalse(RemoteHandler.domainsInSameBranch(null, "commerce"));
        assertFalse(RemoteHandler.domainsInSameBranch("commerce", ""));
        assertFalse(RemoteHandler.domainsInSameBranch(" ", "commerce"));
        assertTrue(RemoteHandler.domainsInSameBranch("commerce", "commerce.uk"));
        assertTrue(RemoteHandler.domainsInSameBranch("commerce.uk", "commerce"));
        assertFalse(RemoteHandler.domainsInSameBranch("commerce.us", "commerce.usa"));
        // Legacy wire values are not newly subjected to the typed validation rule.
        assertTrue(RemoteHandler.domainsInSameBranch("legacy name", "legacy name.uk"));
    }

    @Test void blankContextStillLeavesRegisteredRoutesUnfiltered() {
        var handlers = new EventHandlers(endpoint -> { throw new AssertionError("No local handlers expected"); });
        handlers.add("CHECK", new TestRemote("uk", "commerce.uk"));
        handlers.add("CHECK", new TestRemote("us", "commerce.us"));
        var dispatcher = new EventDispatcher(handlers);
        var event = new NamedEvent("CHECK");
        assertEquals(Set.of("uk", "us"), Set.copyOf(dispatcher.generateDispatchNote(event).getRemoteServices()));
    }

    @Test void explicitContextRetainsSymmetricGenericBranchMatching() {
        var handlers = new EventHandlers(endpoint -> { throw new AssertionError("No local handlers expected"); });
        handlers.add("CHECK", new TestRemote("parent", "commerce"));
        handlers.add("CHECK", new TestRemote("uk", "commerce.uk"));
        handlers.add("CHECK", new TestRemote("us", "commerce.us"));
        var event = NamedEvent.namedBuilder().name("CHECK").domainInContext("commerce.uk").build();
        var dispatcher = new EventDispatcher(handlers);
        assertEquals(Set.of("parent", "uk"), Set.copyOf(dispatcher.generateDispatchNote(event).getRemoteServices()));
    }

    private record TestRemote(String service, String domain) implements RemoteHandler {
        public String getRemoteService() { return service; }
        public String getRemoteServicesDomain() { return domain; }
        public <E extends NamedEvent> void handle(E event) {}
        public Set<Class<? extends NamedEvent>> events() { return Set.of(NamedEvent.class); }
    }
}
