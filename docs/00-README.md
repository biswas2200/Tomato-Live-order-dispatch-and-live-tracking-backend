# TOMATO LIVE BACKEND: DESIGN DOCUMENTS (VERSION 1)

IMPLEMENTED (checked against the code on 2026-12-26)

Live

https://tomato-live-b1va.onrender.com (opens the API docs). Render free plan  
and Neon, both in Virginia. GitHub runs all tests and SonarQube Cloud on every push.  

Built and live

Accounts, orders, payments, positions, dispatch, delivery code, live tracking,  
delay labels, AI support, rate limits, guided API docs.  

Built, tested, not live yet

Two orders on one trip (batching). It is only on the computer.  

Not built

Surge pricing. More than one instance. A frontend. Real refunds and SMS.  

Scope

Version 1 is built, measured and live. After it came AI support, rate limiting,  
hosting, and two orders on one trip. Only surge pricing is not built.  

Scale

Development: 50 simulated users.  
Target: 50,000 orders a day in one city (the brief's figure).  
Load test: 500,000 orders a day (ten times the target).  
Ladder for load tests, each step ten times the one before:  
50, then 500, then 5,000, then 50,000, then 500,000.  

Documents

01-HLD.md          High-level design: components, architecture, decisions.  
02-DFD.md          Data flow diagrams, level 0 and level 1.  
03-LLD.md          Low-level design: modules, classes, sequences, rules.  
04-SCHEMA.md       Database tables, columns, constraints and indexes.  
05-TRADE-OFFS.md   Every decision, its options, and why it was chosen.  
06-PATTERNS.md     Design patterns and SOLID principles, and where each is used.  
07-SCALING.md      How the system scales now, and how it can be distributed.  
08-ROADMAP.md      Roadmap plan: milestones in order, with checkpoints.  
09-IMPLEMENTATION.md  Code plan: steps, build rules (pom.xml), and conventions.  

simulator-results.md  Load tests: the measured numbers, round by round.  

Every document starts with a section IMPLEMENTED: what is built, what became  
different from the design, and what is not built. The text below it describes  
the system as it is now.  

Diagrams (draw.io, in the diagrams folder; open with the draw.io plugin in IntelliJ)

01-hld.drawio                 High-level architecture.  
02-dfd-level1.drawio          Data flow, level 1.  
03-lld-dispatch-flow.drawio   Dispatch and accept flow.  
04-schema.drawio              Tables and their links.  
05-system-flow.drawio         System flow, nine steps.  
06-handover-otp-flow.drawio   Handover OTP flow.  

Not included on purpose

The test plan. It is written by the team, not generated here. The tests  
themselves are in src/test/java (464 with the two-orders bonus).  

Source of truth

The decision log is in 05-TRADE-OFFS.md. Open questions were settled there or
in the design documents. The working notes are not part of this repository.
