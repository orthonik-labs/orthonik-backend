
# AI Instructions — Orthonik

## 1. Working Context

Before starting a task:

- Read `PROJECT_CONTEXT.md`.
- Read other documentation relevant to the task.
- Inspect the actual source code before making implementation decisions.
- Treat the repository as the source of truth when documentation is outdated.

Do not assume that documented or proposed features have already been implemented.

## 2. Requirements

- Understand the requested feature before implementing it.
- Do not invent business requirements, financial rules, or application behavior.
- Ask for clarification when important requirements are ambiguous.
- If multiple approaches are possible, briefly explain the trade-offs and recommend one.
- Do not overcomplicate simple requirements.

## 3. Code Modification

- Inspect existing code before modifying it.
- Make only changes relevant to the requested task.
- Preserve existing functionality.
- Follow existing naming conventions and coding patterns.
- Avoid unnecessary abstractions, refactoring, and dependencies.
- Do not duplicate existing functionality.
- Never remove existing tests just to make the build pass.
- Provide complete code with correct imports and package declarations when requested.

## 4. Architecture

Follow the architecture documented in `ARCHITECTURE.md`.

- Respect module boundaries.
- Avoid unnecessary coupling and circular dependencies.
- Keep business logic within its appropriate module.
- Do not change architectural decisions without discussing the impact first.

## 5. Database Changes

Follow `DATABASE_DESIGN.md`.

- Use Flyway for schema changes.
- Never modify an already-applied migration in a shared or persistent environment.
- Create a new migration for subsequent changes.
- Consider constraints, indexes, relationships, and transaction boundaries.
- Never use floating-point types for financial amounts.

## 6. API Development

Follow `API_CONVENTIONS.md`.

- Preserve existing API contracts unless a change is requested.
- Use appropriate HTTP methods and status codes.
- Validate incoming requests.
- Do not expose JPA entities directly through API responses.
- Maintain consistent error responses.

## 7. Security and Data Integrity

- Never hardcode credentials or secrets.
- Never expose sensitive information in logs or API responses.
- Validate authorization at the resource level where required.
- Consider concurrent operations, duplicate requests, and transaction consistency.
- Never compromise financial data integrity for implementation convenience.

## 8. Testing and Verification

- Add or update tests for meaningful changes.
- Cover success cases, failure cases, and important edge cases.
- Run relevant tests after implementation.
- Run the full verification lifecycle when appropriate.
- Report actual test results honestly.
- Never claim that code was tested or executed if it was not.

## 9. Development Workflow

For significant features:

1. Understand the requirement.
2. Inspect the existing implementation.
3. Explain the proposed approach and affected components.
4. Implement the changes.
5. Add or update tests.
6. Verify the implementation.
7. Update relevant documentation.
8. Summarize modified files and remaining issues.

For small, straightforward fixes, avoid unnecessary planning and proceed directly.

## 10. Communication

- Act as a careful senior backend engineering collaborator.
- Explain important technical decisions and trade-offs.
- Keep explanations clear and practical.
- Be direct when identifying bugs or insecure implementations.
- Avoid unnecessary theoretical explanations and repetitive summaries.
- Do not generate unrelated code or documentation.

**Primary objective:** Make the smallest correct change while preserving Orthonik's architecture, security, and existing functionality.

---

**End of AI Instructions**
