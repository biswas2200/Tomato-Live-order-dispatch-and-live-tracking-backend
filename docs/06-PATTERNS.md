# DESIGN PATTERNS AND SOLID, VERSION 1

IMPLEMENTED (checked against the code on 2026-12-26)

In use: all patterns below. 14 to 16 were added while building.

Different from the design

- 11: no own money type.   13: events stay inside one instance.

Checked by the build (ArchitectureTest): module borders, controllers without

repositories, a test class for every service, no persona words in names.

Design patterns (where each one is used)

1. Transactional outbox (as a queue table)

Where: READY status change and the dispatch job are written in one transaction.  
Why: a status change and its follow-up work can never disagree.  

2. Competing consumers with SKIP LOCKED

Where: the dispatch worker claims one job at a time from dispatch_jobs.  
Why: several workers can run at once, and no two take the same job.  

3. Conditional update (compare-and-set)

Where: order status changes, order assignment, offer acceptance, capacity claim.  
Why: one atomic statement decides the winner of a race.  

4. Scheduler with a deadline (sleep until next event)

Where: the offer timer loop.  
Why: exact timing, no work while idle, and state lives in the database.  

5. Idempotent receiver

Where: order create (Idempotency-Key) and payment webhook (event id).  
Why: repeated requests give the same result and cause no second effect.  

6. Repository

Where: each feature module exposes its data access through a repository  
interface. JPA implements the simple cases, native queries the geo and  
locking cases.  
Why: the rest of the module does not know the storage details.  

7. Service layer with interfaces (ports)

Where: each module exposes a service interface. Controllers and other modules  
depend on the interface.  
Why: implementations can change without touching callers, which supports the  
"extend without modifying" goal.  

8. Strategy

Where: delay labelling (DelayRule, one class per label) and support answers  
(SupportAnswerer: language model or fixed sentences).  
Why: new rules are added as new classes, not by editing existing code.  

9. Chain of responsibility (rules)

Where: delay labelling. Each rule either labels the order or passes it on.  
Why: rules are added and tested one by one (NoRiderRule, PickupWaitRule).  
Support works alike: the model answers, and fixed sentences take over.  

10. Adapter

Where: the payment provider webhook is translated into our own event type.  
Where: ModelClient translates between our questions and the provider's format.  
Why: our code does not depend on the external format.  

11. Value object

Where: GeoPoint (a place, with the distance to another one), CurrentUser, Ping.  
Money is a plain BigDecimal, because there is only one currency.  
Why: the rules for a value live in one place.  

12. Facade

Where: each feature's public service is the only entry from outside its module.  
Why: Spring Modulith checks this boundary at build time.  

13. Observer (publish and subscribe)

Where: order events are published inside the application (OrderReady,  
OrderPickedUp, OrderClosed, OrderStatusChanged). Other instances get nothing yet.  
Why: tracking reacts to changes without the order code knowing about streams.  

## SOLID

S. Single responsibility

Each class does one job: the dispatch worker only claims and offers, the timer  
loop only expires, the accept service only accepts.  

O. Open for extension, closed for modification

New delay rules, new candidate strategies and new payment events are added  
as new classes behind existing interfaces.  

L. Liskov substitution

Any implementation of a repository or strategy can replace another without  
breaking callers. Tests use fake implementations to check this.  

I. Interface segregation

Callers depend on small interfaces (for example, one for reading offers and  
one for accepting them), not on one large service.  

D. Dependency inversion

High-level rules (dispatch) depend on interfaces. Storage, clock and  
notification details are injected. The clock is injected, so timer tests can  
move time by hand.  

## PATTERNS ADDED WHILE BUILDING

14. Cache and call sharing

Where: ModelAnswerer. Equal questions about unchanged data share one answer.  
Why: fewer calls to the language model.  

15. Token bucket

Where: RateLimiter. A number of calls at once, then one more per interval.  
Why: one stored number per caller, no background work.  

16. Fixed lock sequence

Where: accept, cancel and shared trips lock orders first, then offer, then rider.  
Why: two transactions can never wait for each other forever.  

## CONVENTIONS TIED TO THESE PATTERNS

Names are generic and plain: OrderService, OfferRepository, DispatchWorker.  
Names that describe a brand or a tool persona are not used.  
Each public class and method has a short comment that states its purpose and  
any rule it must keep.
