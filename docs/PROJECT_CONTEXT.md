
# Orthonik — Project Context

## 1. Project Overview

**Project Name:** Orthonik  
**Component:** Backend API  
**Architecture:** Modular Monolith  
**Project Type:** Fintech Application  
**Repository:** `orthonik-backend`

Orthonik is a fintech project currently under backend development.

The backend is being developed using Java and the Spring ecosystem, with an emphasis on maintainability, modularity, security, and scalability.

The exact business requirements and feature scope are still being defined. Do not assume specific financial features or business rules until they are confirmed.

---

## 2. Technology Stack

### Core Technologies

- Java 25
- Spring Boot 4.2.0
- Maven
- PostgreSQL
- Spring Data JPA
- Hibernate
- Spring MVC (Spring Boot 4 WebMVC starter)

### Additional Libraries and Tools

- Lombok — Reduces boilerplate Java code.
- MapStruct — Compile-time DTO and entity mapping.
- Flyway — Database schema versioning and migration management.
- Spring Security — Authentication and authorization.
- Spring Boot Actuator — Application health and monitoring.
- Spring Boot DevTools — Development productivity.
- Spring Validation — Request and data validation.
- Springdoc OpenAPI — API documentation and Swagger UI.
- JUnit 5 — Unit and integration testing.
- Mockito — Mocking dependencies in unit tests.
- MockMvc — Controller/API testing.

### Build and Development

- Maven Wrapper (`./mvnw`)
- IntelliJ IDEA
- Git and GitHub
- Ubuntu Linux

---

## 3. Architecture

The application follows a **Modular Monolith** architecture.

The application is deployed as a single Spring Boot application, but its internal structure is divided into independent business modules.

Each module should have clear responsibilities and boundaries.

### Architectural Principles

- Organize code by business feature rather than technical layer alone.
- Keep business logic inside the appropriate module.
- Avoid unnecessary coupling between modules.
- Expose only the functionality other modules actually need.
- Keep infrastructure concerns separate from business logic.
- Avoid introducing microservices unless there is a strong architectural reason.

### Proposed Package Structure

```text
com.orthonik.backend
│
├── OrthonikBackendApplication.java
│
├── common/
│   ├── config/
│   ├── exception/
│   ├── response/
│   └── util/
│
├── modules/
│   ├── identity/
│   ├── user/
│   ├── account/
│   ├── transaction/
│   ├── ledger/
│   └── notification/
│
└── infrastructure/
    ├── security/
    ├── persistence/
    └── integration/
```

**Note:** This is a proposed structure, not confirmation that every module has already been implemented. Final module boundaries will depend on the confirmed business requirements.

---

## 4. Database and Persistence

**Database:** PostgreSQL  
**ORM:** Hibernate through Spring Data JPA  
**Migration Tool:** Flyway

### Database Rules

- Flyway is responsible for database schema changes.
- Hibernate must not automatically create or update the production schema.
- Use `ddl-auto: validate`.
- Keep database migrations version-controlled.
- Use meaningful migration names.

Example:

```text
src/main/resources/
└── db/
    └── migration/
        ├── V1__initial_schema.sql
        ├── V2__create_users_table.sql
        └── V3__create_accounts_table.sql
```

Use uppercase `V`, followed by a version, two underscores, and a descriptive migration name.

Never modify an already-applied migration in a shared or persistent environment. Create a new migration instead.

---

## 5. DTO and Mapping Strategy

Use MapStruct for compile-time mapping between:

- Request DTOs
- Response DTOs
- Entities
- Other application data models

Avoid manually writing repetitive mapping logic when MapStruct is appropriate.

Use Lombok to reduce boilerplate code where it improves readability.

Do not use Lombok indiscriminately on JPA entities. Be careful with generated `equals()`, `hashCode()`, and `toString()` methods, especially when entities contain relationships.

---

## 6. Security

Spring Security is part of the selected technology stack.

Security implementation should follow established best practices:

- Never store plaintext passwords.
- Use a secure password-hashing algorithm.
- Validate and authorize incoming requests.
- Keep authentication and authorization responsibilities clear.
- Avoid exposing sensitive information in API responses or logs.
- Protect financial operations against unauthorized access and manipulation.

Do not assume a particular authentication mechanism or token strategy has been finalized until confirmed.

---

## 7. Configuration and Environment Variables

Application configuration is maintained in:

```text
src/main/resources/application.yml
```

Local environment variables are stored in `.env`.

The `.env` file must never be committed to Git.

Use `.env.example` as a safe configuration template.

The project is considering `dotenv-java` for local environment variable loading.

Never place actual credentials, passwords, API keys, database secrets, or private keys in project documentation.

---

## 8. Testing Strategy

Testing is an important part of development.

Use:

- JUnit 5 for test cases.
- Mockito for unit testing and mocking.
- MockMvc for MVC/controller testing.
- Spring Boot test support for integration testing.

Tests should cover:

- Business logic
- Validation
- Error handling
- Security
- Database interactions
- Important application workflows

Do not sacrifice test quality merely to achieve a high coverage percentage.

---

## 9. Development Guidelines

When implementing new features:

1. Understand the existing codebase before making changes.
2. Respect existing architectural boundaries.
3. Avoid unnecessary dependencies.
4. Keep controllers thin.
5. Put business logic in appropriate application/service components.
6. Use DTOs instead of exposing JPA entities directly through APIs.
7. Validate incoming requests.
8. Handle exceptions consistently.
9. Add or update tests.
10. Add Flyway migrations when database schema changes are required.
11. Update relevant documentation.
12. Verify the project builds successfully.

Prefer simple, maintainable solutions over unnecessary abstractions.

---

## 10. AI Assistant Instructions

When working on Orthonik:

- Act as a senior backend engineering assistant.
- Understand the existing implementation before suggesting architectural changes.
- Do not invent existing classes, methods, endpoints, database tables, or features.
- Ask for clarification when business requirements are ambiguous.
- Explain architectural decisions and their trade-offs.
- Provide complete code with correct package names and imports when requested.
- Keep implementations consistent with Java 25 and Spring Boot 4.2.0.
- Do not introduce dependencies without explaining why they are needed.
- Preserve existing functionality when modifying code.
- Do not make large unrelated refactors.
- Consider security, data integrity, and financial correctness in every relevant implementation.
- Treat the actual repository code as the source of truth if documentation is outdated.

Before implementing a major feature, explain the proposed approach and affected components.

---

**End of Project Context**
