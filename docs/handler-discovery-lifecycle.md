# Remote Handler Discovery and Lifecycle

This document describes how Event Router services discover remote event handlers,
the behaviour of the current implementation, and design questions that should be
resolved before the discovery mechanism is considered production-ready.

## Purpose

An Event Router service discovers its local `@EventHandler` methods when the
application starts. Handlers with global access are advertised to other services
using an `EventsHandledByService` message.

Each advertisement contains:

- the service ID
- the service domain
- the complete set of global event names handled by that service

Services consume these advertisements and add corresponding remote handlers to
their local routing table.

## Current Discovery Flow

Given two services, A and B:

1. Service A starts and discovers its annotated handlers.
2. A publishes its `EventsHandledByService` advertisement.
3. A starts consuming advertisements from other services.
4. Service B starts and publishes its advertisement.
5. A consumes B's advertisement and registers B's remote handlers.
6. Events published by A after discovery can be routed to B.

Events raised before A discovers B are not buffered for B and are not replayed
by Event Router. This means late-starting services begin receiving routed events
only after their handler advertisement has been processed.

## Role of the Registration Store

`RemoteServiceHandledEventsStore` holds the latest remote-handler advertisement
known for each service.

The store is local working state, while Kafka is the communication mechanism.
The registrar uses the stored previous value to compare an incoming
advertisement with the last known value and determine which remote handlers were
added or removed.

The default in-memory implementation:

- requires no application setup
- is sufficient for a playground and simple deployments
- is rebuilt from advertisements consumed after startup
- is discarded when the application stops

A persistent implementation may:

- preserve the last known routing state across restarts
- reduce recovery time
- allow startup when Kafka is temporarily unavailable

Persistent state can also become stale. It should not be treated as authoritative
unless the discovery protocol defines expiry, reconciliation, and service-removal
behaviour.

The store interface remains useful even if Kafka becomes the authoritative source
because it separates the discovery protocol from local state management.

## Startup Order

If a new Kafka consumer group starts with `auto.offset.reset=latest`, it may not
read advertisements published before it began consuming.

For example:

1. A starts and advertises its handlers.
2. B starts later with a new consumer group.
3. A receives B's new advertisement.
4. B may not receive A's earlier advertisement.

This can produce asymmetric routing knowledge: A knows about B, while B does not
know about A.

For an initial playground, configuring consumers with
`auto.offset.reset=earliest` allows a new consumer group to rebuild its in-memory
store from retained advertisements.

## Service Removal and Stale Registrations

The current protocol does not distinguish between:

- a service that has stopped temporarily
- a service that has been permanently removed
- a service that is unreachable
- a stale advertisement left in Kafka or persistent storage

Deleting a Kafka topic or manually editing broker data is not a suitable normal
maintenance mechanism. Removal should eventually be represented by the protocol
itself.

Possible approaches include:

### Explicit Deregistration

A service publishes an empty registration or tombstone during graceful shutdown.

This is simple, but it does not cover crashes, network partitions, or forced
termination.

### Registration Expiry

Advertisements contain a timestamp or lease duration. A registration is removed
unless the service refreshes it periodically.

This handles failed services but introduces heartbeat traffic, clock and timeout
considerations, and temporary routing changes during outages.

### Compacted Kafka Topic

The registration topic is configured for log compaction and each advertisement is
keyed by service ID. Kafka retains the latest known registration for each service.
A tombstone keyed by service ID removes a registration.

This provides a durable latest-state model, but still requires a decision about
unexpected service failure and whether registrations should expire.

### Discovery Request and Response

A starting service publishes a discovery request. Running services respond by
republishing their current handler sets.

This avoids replaying all historical advertisements but requires an additional
protocol and does not by itself remove stale registrations.

## Candidate Direction

A likely production design is:

1. Use a compacted registration topic.
2. Key every advertisement by service ID.
3. Treat each advertisement as the complete current handler set for that service.
4. Consume retained registrations when a service starts.
5. Publish tombstones for deliberate service removal.
6. Decide separately whether unexpected failures require leases or periodic
   re-advertisement.

This is a candidate design, not current behaviour.

## Playground Scenarios

The playground should exercise at least these scenarios:

1. A and B start together and discover each other.
2. A starts before B; A routes to B only after B advertises.
3. B starts later and reconstructs A's earlier registration.
4. A service restarts and rebuilds its in-memory registration state.
5. A service changes its set of global handlers.
6. Two services in sibling domains do not route events to each other.
7. A parent-domain service can communicate with services in its child domains.
8. A removed or stopped service leaves a stale registration, documenting current
   behaviour until lifecycle handling is implemented.

## Open Decisions

- Is temporary unavailability different from permanent removal?
- Should remote registrations expire?
- How frequently should services re-advertise?
- Should events raised before handler discovery be dropped, buffered, or retried?
- Is Kafka the authoritative registration store?
- Should persistent local stores be supported or only treated as caches?
- What operational visibility is required for current and stale registrations?

