# IMPLEMENTATION PLAN, VERSION 1

IMPLEMENTED (checked against the code on 2026-12-26)

Built: the build rules, the code layout and the test-first way of working.

464 tests with the two-orders bonus. Database and race tests use a real PostGIS.  
GitHub runs them on every push, then SonarQube Cloud checks quality.  
The build stops on: wrong Java version, an AI library, broken module borders, a  
controller that uses a repository, a service without a test, a persona word.  

This is the plan for writing code. The roadmap is in 08-ROADMAP.txt.

1. BUILD RULES (pom.xml)

Maven Enforcer: require Java 25, Maven and the Spring Boot parent version.  
Dependency rules: no AI library. The language model is called with plain HTTP.  
Naming rule: class and package names are generic and plain. A check fails the  
build if a name contains a persona or brand word (for example, "assistant").  
Testing rule: the build fails when a public service class has no test class.  
Modularity: Spring Modulith tests run in the build. ArchUnit rules run in the build.  
Each rule is a test or an enforcer setting in pom.xml, so the build enforces it.  

## 2. CODE LAYOUT

src/main/java/com/tomatolive/backend/  
orders/        controllers, services, repositories, DTOs, state machine  
riders/        rider profile and capacity  
location/      ping endpoint, batching, upserts  
dispatch/      queue worker, nearest-rider query, offers, timer loop, accept  
tracking/      SSE streams, ETA  
payments/      webhook, event store  
accounts/      signup, login, tokens, admin seed  
outlets/       outlets and fleets  
handover/      delivery code  
delays/        delay rules  
support/       answers to questions  
eval/          test people  
shared/        ProblemDetail handling, Clock bean, configuration  
src/main/resources/db/migration/   Flyway files (V1, V2, ...)  
simulator/                         Python simulator (outside the Java code)  
scripts/                           start, demos, demo accounts, support evaluation  
docs/                              design documents (this folder)  

## 3. CONVENTIONS

Each public class and method has a short comment that says what it does and  
which rule it must keep. These comments are the code documentation.  
Methods are short. A class does one job (see 06-PATTERNS.txt).  
No magic numbers: limits (30 seconds, 60 seconds, 5 seconds, radius, caps)  
are named constants or configuration properties with a default.  
Secrets come from environment variables only.  

## 4. TEST-FIRST WORKFLOW (TDD)

For each rule: write a failing test, make it pass, then clean up.  
Race rules are tested against the real PostGIS container.  
Timer rules are tested with a fake Clock and with real time (Awaitility).  
The test plan document is written by the team. It is not generated here.  

5. ORDER OF IMPLEMENTATION (MATCHES 08-ROADMAP.txt)

All steps are done (see 08-ROADMAP.txt).  
M0 configuration and test container.  
M1 migrations for each table, with constraint tests.  
M2 order service with the state machine and idempotent create.  
M3 location ingestion with batching.  
M4 dispatch: query, queue, offers, timer loop, accept.  
M5 tracking streams and ETA.  
M6 payment webhook.  
M7 security, errors and API docs.  
M8 simulator and load ladder.  
M9 deploy.  

## 6. WHAT TO REVIEW AT EACH STEP

The step's checkpoint in 08-ROADMAP.txt passes.  
The build rules in section 1 pass.  
The decisions log (05-TRADE-OFFS.txt) is updated if a decision changed.  
Open questions (in the TomatoLive folder) are updated if one was answered.  

## 7. KNOWN GAPS BEFORE IMPLEMENTATION

All four were decided on 2026-12-24 (see 03-LLD.txt, sections 2, 6, 10, 11).
