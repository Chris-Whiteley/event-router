package io.github.chriswhiteley.eventrouter.global.register;

import io.github.chriswhiteley.eventrouter.EventHandlers;
import io.github.chriswhiteley.eventrouter.global.register.data.EventsHandledByService;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;

class HandlerAdvertisementRefreshTest {
    @Test void successfulAdvertisementIsRepeatedForLateSubscribers() {
        var ticker = new AtomicLong(1);
        var sent = new ArrayList<EventsHandledByService>();
        var handlers = new EventHandlers(endpoint -> { throw new AssertionError(); });
        var advertiser = new HandledProducer(sent::add, handlers, "uk", "commerce.uk", ticker::get);
        try {
            advertiser.produceGlobalEventsHandledByThisService();
            assertEquals(1, sent.size());
            ticker.addAndGet(TimeUnit.SECONDS.toNanos(29));
            advertiser.refreshIfDue();
            assertEquals(1, sent.size());
            ticker.addAndGet(TimeUnit.SECONDS.toNanos(1));
            advertiser.refreshIfDue();
            assertEquals(2, sent.size());
            assertEquals(sent.getFirst(), sent.getLast());
        } finally { advertiser.onShutdown(); }
    }
}
