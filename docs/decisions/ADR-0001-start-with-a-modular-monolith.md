# ADR-0001: Start with a modular monolith

- **Status:** Accepted for the learning and first implementation stages
- **Date:** 2026-12-22

## Context

The target system is large (100 million URL creations per day and a 10:1 read-to-write ratio), but beginning with many microservices would add deployment, networking, and debugging complexity before the core domain is understood.

## Decision

Start with one Spring Boot application, organised into clear modules such as `url`, `id`, `analytics`, and `common`. Keep dependencies between modules explicit. Deploy more than one identical application instance when we reach the horizontal-scaling phase.

## Why

- A learner can run and debug the whole system locally.
- A single deployable unit reduces early infrastructure overhead.
- Clear package boundaries preserve the option to extract a module into a service later.
- Stateless application instances can still scale horizontally; microservices are not a prerequisite for horizontal scaling.

## Trade-offs

- Modules share one process and deployment lifecycle initially.
- We must prevent package boundaries from becoming meaningless folders.
- A module should be extracted only when independent scaling, ownership, fault isolation, or deployment cadence justifies the operational cost.

## Revisit when

Traffic measurements or team/operational needs show that a module needs independent deployment, scaling, or failure isolation.
