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

## Architectural Boundaries

Remote-handler discovery has three separate layers:

1. A framework integration discovers application handlers and participates in
   application startup and shutdown. Micronaut and Spring integrations can do
   this differently while producing the same advertisement.
2. The Event Router discovery protocol defines the meaning and lifecycle of
   advertisements without depending on a messaging product.
3. A transport integration delivers advertisements using Kafka, RabbitMQ, or
   another messaging implementation.

The core protocol should describe behaviours such as publishing complete handler
sets, replacing older registrations, expiry, and deregistration. Concepts such
as Kafka topics, consumer offsets, log compaction, RabbitMQ exchanges, and queues
belong in transport integrations.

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

The store is local working state, while the configured messaging transport is
the communication mechanism.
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
- allow startup when the messaging transport is temporarily unavailable

Persistent state can also become stale. It should not be treated as authoritative
unless the discovery protocol defines expiry, reconciliation, and service-removal
behaviour.

The store interface remains useful even if a messaging transport provides
durable registration state because it separates the discovery protocol from
local state management.

## Startup Order

A newly started service needs a way to discover advertisements sent before it
started. How this is achieved depends on the transport. It may use retained
messages, periodic re-advertisement, or a discovery request and response.

In the current Kafka implementation, a new consumer group using
`auto.offset.reset=latest` may not read advertisements published before it began
consuming.

For example:

1. A starts and advertises its handlers.
2. B starts later with a new consumer group.
3. A receives B's new advertisement.
4. B may not receive A's earlier advertisement.

This can produce asymmetric routing knowledge: A knows about B, while B does not
know about A.

For the initial Kafka playground, configuring consumers with
`auto.offset.reset=earliest` allows a new consumer group to rebuild its
in-memory store from retained advertisements.

## Service Removal and Stale Registrations

The current protocol does not distinguish between:

- a service that has stopped temporarily
- a service that has been permanently removed
- a service that is unreachable
- a stale advertisement left in the messaging system or persistent storage

Deleting transport infrastructure or manually editing broker data is not a
suitable normal maintenance mechanism. Removal should eventually be represented
by the protocol itself.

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

### Discovery Request and Response

A starting service publishes a discovery request. Running services respond by
republishing their current handler sets.

This avoids replaying all historical advertisements but requires an additional
protocol and does not by itself remove stale registrations.

## Transport-Agnostic Candidate Protocol

A portable production protocol could:

1. Treat each advertisement as the complete current handler set for one logical
   service.
2. Publish the complete advertisement at startup and whenever handlers change.
3. Republish periodically so late-starting services can discover running
   services without requiring transport-specific retained state.
4. Include a revision or generation value so older advertisements cannot replace
   newer state.
5. Include a last-seen time or lease duration so abandoned registrations can
   expire.
6. Publish a best-effort deregistration during graceful shutdown.
7. Optionally support a discovery request that prompts running services to
   advertise immediately.

This is a candidate direction, not current behaviour. Individual transports may
provide stronger or more efficient ways to implement parts of the protocol.

## Transport Implementation Options

### Kafka

A Kafka integration may use a compacted registration topic:

- key each advertisement by logical service ID
- retain the latest registration for each service through log compaction
- consume retained registrations when a router instance starts
- publish a tombstone keyed by service ID for deliberate removal

Compaction optimises durable latest-state recovery. It does not by itself detect
crashes or distinguish temporary unavailability from permanent removal, so
leases or periodic re-advertisement may still be required.

### RabbitMQ

A RabbitMQ integration may use:

- a durable exchange and per-router-instance queues for advertisements
- periodic full-state advertisements
- message expiry aligned with registration leases
- a discovery request that prompts active services to advertise

The RabbitMQ implementation does not need to reproduce Kafka compaction. It only
needs to satisfy the discovery protocol's behaviour.

## Service and Instance Identity

A logical service may run as multiple application instances. These identities
must not be treated as the same concept:

- the **service ID** identifies the logical event destination, such as
  `orders-service`
- the **instance ID** identifies one running router process

Every running router instance needs a complete view of remote registrations.
Using the logical service ID as a competing-consumer group may deliver each
advertisement to only one instance rather than every instance. Transport
integrations must therefore provide broadcast-style discovery to router
instances while preserving the intended load-balancing behaviour for application
events.

The current Kafka integration uses the logical service ID as the consumer group
for both application events and handler advertisements. This is suitable for a
single router instance per service, but it is a known limitation for replicated
services:

- application-event consumers should share the logical service ID so that an
  event is handled by one service instance
- discovery consumers need an instance-specific subscription so that every
  router instance receives every registration update

An instance ID does not need to become part of an application's event-routing
identity. It is transport-level subscription identity used to keep the local
router state of each running process complete.

## Playground Scenarios

The initial playground should exercise:

1. A and B start together and discover each other.
2. A starts before B; A routes to B only after B advertises.
3. B starts later and reconstructs A's earlier registration.
4. A service restarts and rebuilds its in-memory registration state.
5. A service changes its set of global handlers.
6. Two services in sibling domains do not route events to each other.
7. A parent-domain service can communicate with services in its child domains.
8. A removed or stopped service leaves a stale registration, documenting current
   behaviour until lifecycle handling is implemented.

A later scaling scenario should run multiple instances of one logical service
and verify both behaviours:

1. Each application event is handled by only one service instance.
2. Every router instance receives every handler-registration update.

The second behaviour is expected to expose the current discovery consumer-group
limitation until service and instance subscription identities are separated.

## Open Decisions

- Is temporary unavailability different from permanent removal?
- Should remote registrations expire?
- How frequently should services re-advertise?
- Should events raised before handler discovery be dropped, buffered, or retried?
- Is the messaging transport authoritative, or does it only distribute
  advertisements?
- Should persistent local stores be supported or only treated as caches?
- How should service IDs and running instance IDs be represented?
- Which discovery guarantees must every transport implementation provide?
- What operational visibility is required for current and stale registrations?
