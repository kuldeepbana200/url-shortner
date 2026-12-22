# Learning log

This file is our running notebook. After each work session, add the concepts we learned, what we changed, why we changed it, and how we verified it.

## Session 0 — Repository bootstrap

### What we did

- Chose Java 21 and Maven.
- Created the minimal Spring Boot application entry point.
- Added Actuator so the application can expose a basic health endpoint.
- Chose a modular monolith as the starting deployment model.
- Added the initial capacity calculations and architecture diagrams.

### Why

We need a small, runnable starting point before implementing URL creation, ID generation, persistence, caching, or messaging. The README and ADRs capture the current design intent so the project can be understood later without relying on chat history.

### Verify

1. Open the project as a Maven project in IntelliJ IDEA.
2. Confirm the Project SDK and Maven runner use JDK 21.
3. Run `mvn test` (or the Maven Wrapper once it is added).
4. Run the application and open `http://localhost:8080/actuator/health`.

### Result

_To be filled in after the learner runs the project locally._

## Session template

Copy this section for each new learning session:

### Concepts learned

- 

### Files created or changed

- 

### What the code does

- 

### Why this design was chosen

- 

### Alternatives and trade-offs

- 

### Tests / commands run and results

- 

### Questions to revisit

- 
