# Good Practices

The code conventions the maintainer checks in review, written down for contributors and the agents
that help them. Read this before writing code. [`CLAUDE.md`](CLAUDE.md) holds the build commands and
the parser, AST and context-root rules; [`CONTRIBUTING.md`](CONTRIBUTING.md) the pull request process;
[`AGENTS.md`](AGENTS.md) the workflows for AI agents.

Every change should fix its problem **and** leave the code it touches a little better. Each rule
says what belongs in your pull request and what is better proposed as a follow-up, so that
improving the code never turns a small fix into a sprawling one.

Security concerns are not code-quality findings: follow [`SECURITY.md`](SECURITY.md) instead.

## Rules

### Exception tests use `assertThrows`
**Rule:** A test that expects an exception uses `assertThrows`, never assertions inside a `catch` block.
**Why:** Assertions inside `catch` also pass when nothing is thrown, so the test can't fail for the reason it names (#772).
**In this PR:** Capture the exception from `assertThrows` and assert on its type, message or reason.
**Follow-up:** Converting the remaining try/catch tests in a test class you touched.
**Example:**
```java
// Before
try {
    new OgnlContext((MemberAccess) null, null, null);
} catch (Exception e) {
    assertInstanceOf(IllegalArgumentException.class, e);
}
// After
IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
        () -> new OgnlContext((MemberAccess) null, null, null));
assertEquals("MemberAccess implementation must be provided - null not permitted!", e.getMessage());
```

### A test fails when the fix is reverted
**Rule:** Every fix comes with a test that fails without it, including the boundary cases.
**Why:** A suite that stays green with the fix reverted proves nothing about the fix; reviews have found changes where reverting every changed line still left all tests passing (#682, #688).
**In this PR:** Revert the production change locally and watch the new test fail. Cover the boundary values and the "does not throw" side, not only the failing input (#590).
**Follow-up:** None.
**Example:** a literal-overflow fix tests `2147483647` and `-2147483648` as accepted and `2147483648` as rejected, not just one large number.

### Test names read as sentences; value ranges are parameterized
**Rule:** Name a test after the behaviour it pins, in camelCase sentence form, and run one behaviour over many values with `@ParameterizedTest`.
**Why:** The name is what a failure report shows; a sentence says what broke without opening the file.
**In this PR:** New tests follow this. In a class that uses another naming style (`test_Throwable_Reason`), match the class.
**Follow-up:** Renaming the existing tests of a touched class.
**Example:**
```java
@ParameterizedTest
@ValueSource(strings = {"2147483648", "-2147483649"})
void intLiteralOutOfRangeIsRejected(String literal) { ... }
```

### Code that may be backported compiles on Java 8
**Rule:** A change that may be backported to `ognl-3-4-x` uses only Java 8 APIs and syntax, tests included.
**Why:** `main` builds on Java 17 and `ognl-3-4-x` on Java 8; a backport should go over unchanged (#644, #682). Compiled mode (`ognl.enhance`, `Ognl.compileExpression`) is frozen on that branch (see the README), so changes confined to it never go there.
**In this PR:** No `List.of`, `Map.of`, `var`, records, switch expressions, `InputStream.readAllBytes()` and the like outside compiled mode, unless the change is clearly `main`-only.
**Follow-up:** None.
**Example:**
```java
// Before
List<String> names = List.of("a", "b");
// After
List<String> names = Arrays.asList("a", "b");
```

### SonarCloud findings on new code are fixed in the PR
**Rule:** Fix what the SonarCloud quality gate reports on new code; leave pre-existing findings alone.
**Why:** The gate must pass on every PR (see the SonarCloud section of [`CLAUDE.md`](CLAUDE.md)), and mixing old cleanups into a fix or backport makes it harder to review (#725, follow-up issue #726).
**In this PR:** Fix the findings on the lines you added or changed. Moved code counts as new code, so wrap legacy code at the caller instead of extracting or renaming its body.
**Follow-up:** Pre-existing findings in touched classes, as their own issue.
**Example:** a caught exception that is neither logged nor rethrown (`java:S1166`) in your new code is fixed here; the same pattern ten methods away is a follow-up.

### No boolean flag arguments
**Rule:** Don't add a `boolean` parameter that switches a method between two behaviours.
**Why:** A flag makes a method do two things and makes every caller carry a decision it didn't make.
**In this PR:** Name the two behaviours as two methods, or lift the decision into a named step before or after the call, leaving existing signatures untouched.
**Follow-up:** Existing flag arguments you didn't add.
**Example:**
```java
// Before
Object resolve(String name, boolean failWhenMissing)
// After
Object resolve(String name)
Object resolveOrFail(String name)
```

### Don't reassign method parameters
**Rule:** Never assign a new value to a method parameter.
**Why:** The reader can no longer trust that a parameter holds what the caller passed.
**In this PR:** Put the derived value in a new local and use it from there on.
**Follow-up:** Existing reassignments on lines you didn't change.
**Example:**
```java
// Before
name = name.trim();
// After
String trimmed = name.trim();
```

### Deprecations carry `since`, `forRemoval` and a removal issue
**Rule:** Every deprecation is the Javadoc `@deprecated` tag, the `@Deprecated(since = "X", forRemoval = true)` annotation, and an issue to remove it in the next major version.
**Why:** Without `forRemoval` the compiler warning is the weak one, without `since` users can't tell how long the replacement has existed, and without an issue nothing tracks the removal.
**In this PR:** Javadoc `@deprecated since X, use {@link Y}` plus the annotation; `since` is the root `pom.xml` version without `-SNAPSHOT`. Don't name the removal version or issue in the Javadoc. On `ognl-3-4-x` (Java 8) the annotation takes no elements: use a bare `@Deprecated` with the same Javadoc.
**Follow-up:** The removal issue for the next major version (4.0), labelled `breaking`. Existing deprecations in a touched class that lack `since` or `forRemoval`, such as those in `OgnlContext`.
**Example:**
```java
/** @deprecated since 3.5.0, use {@link #withRoot(Object)} */
@Deprecated(since = "3.5.0", forRemoval = true)
public void setRoot(Object value) { ... }
```

### `@since` on new types, not on their members
**Rule:** A new type carries `@since` once, on the type. Member-level `@since` is only for members added to a type that already existed.
**Why:** Member tags in a new type repeat the type tag.
**In this PR:** One `@since` on each new type; one on each member you add to an existing type.
**Follow-up:** None.
**Example:** `PropertyResolver` has `@since 3.5.0` on the interface and none on `candidates(...)`.

### No TODOs that point at unfiled issues
**Rule:** Don't write `// TODO(#NNN)` unless the issue exists, and prefer no TODO at all.
**Why:** A TODO pointing at nothing tells readers a task is tracked when it isn't, and rots in place; `main` still carries TODOs from the original authors that nobody tracks.
**In this PR:** Leave it out of the code; put the concern in the PR description.
**Follow-up:** A real concern becomes an issue, including one raised by an old TODO in a method you touched.
**Example:**
```java
// Before
// TODO: This feels really inefficient, must be some better way
// After: no comment; "Suggested follow-ups" in the PR description says it
```

### Default to no comment
**Rule:** Write a comment only for what can't live anywhere better, and a Javadoc that claims no more than the code does.
**Why:** A comment is untested and drifts silently. Reviews have asked to drop comments that restate a field name (#762) or are longer than the method they describe (#644), and to correct Javadoc that promised more than the code delivered (#765).
**In this PR:** Put what the code does into names, an invariant into a test, and history into the commit message or PR description. Match the comment density of the file.
**Follow-up:** None.
**Example:**
```java
// Before
// the property resolver
private PropertyResolver propertyResolver;
// After
private PropertyResolver propertyResolver;
```

## General principles

What to look for in a diff, beyond the rules above:

- **One reason to change.** A method or class that gains a second, unrelated job should be split while it is still small.
- **Duplication the PR introduces.** Copying a block to change one line usually means a helper with a value parameter, not a flag.
- **Small, named steps.** A long method reads better as a few private methods whose names say what each step does.
- **Types over `Object`.** Give a field or slot the type it holds instead of `Object` and a cast (#656).
- **Names say what is decided.** A method that gates something is named for the condition it checks (#682).
- **No hidden retention.** A cache or static map must not keep classes or class loaders alive longer than their owner (#656, #682).
- **Tests that can fail.** Assert on outcomes, so the test fails when the behaviour it names breaks.

Apply these to code the PR touches. A principle violated in code the PR doesn't touch is a follow-up.

## Rules kept in CLAUDE.md

[`CLAUDE.md`](CLAUDE.md) states these, and they apply in review as written there:

- The grammar is edited only in `ognl/src/main/jjtree/ognl.jjt`.
- The `AST*.java` node classes are hand-maintained.
- Nested evaluations preserve the original context root.
- Public methods of `Ognl` are stable API.

## Follow-up issues

Follow-ups are filed as GitHub issues in [orphan-oss/ognl](https://github.com/orphan-oss/ognl/issues). A draft carries:

- **Title:** plain, imperative, specific (`Convert try/catch exception tests in OgnlRuntimeTest to assertThrows`). Prefix `[3.4.x]` for work on `ognl-3-4-x` only, `Compiled mode:` for a compiled-mode divergence.
- **Label:** `improvement` for a code change, `bug` for a defect, `breaking` for a removal in the next major. Never a new label, and never the ones Renovate uses (`dependencies`, `java`, `github_actions`, `automerge`).
- **Body:** what to change, which files, why it is worth doing, and the PR it came out of.

Contributors put the same text in a "Suggested follow-ups" section of their PR description, and the
maintainer files it.
