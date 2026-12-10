# Cache Lifetime (#766) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Lock in "cache entries live until `clearCache()`" with a class-loader regression test, and document the policy.

**Architecture:** No production behaviour changes. One new JUnit 5 test proves `OgnlRuntime.clearCache()` releases every throw-away class loader once the JDK's `Introspector` cache has been flushed. Javadoc on `OgnlCache` and `OgnlRuntime.clearCache()` plus a README FAQ entry state the policy.

**Tech Stack:** Java 17 (`maven.compiler.source` on `main`), JUnit Jupiter, Maven wrapper.

**Spec:** `docs/superpowers/specs/2026-12-10-cache-lifetime-design.md`

## Global Constraints

- `main` only. No change to `ognl-3-4-x`.
- No production code changes beyond Javadoc.
- `clearCache()` must not call `Introspector.flushCaches()`: it is a global JDK cache that other libraries share.
- The test must pass both before and after Alex's #686 method-cache PR, so it uses only public API (`Ognl`, `OgnlRuntime.clearCache()`), no reflection into `OgnlCache`.
- Wait for the collector with a bounded loop (at most 5 seconds), never with a single `System.gc()` call.

## Review Focus

- **The test passes for the wrong reason.** If it reads only cached data, or the loaders are never retained, the final assertion is meaningless. Task 1 covers this with the intermediate "still held after the Introspector flush" assertion and with a step that deliberately breaks `clear()`.
- **GC timing on a loaded CI machine.** A single `gc()` can miss. The bounded polling loop covers this, and the "still held" assertion cannot flake because the loaders are strongly held at that point.
- **A bean class that escapes its throw-away loader.** If `Bean` references a test class, defining it under the platform loader fails with `NoClassDefFoundError`. Task 1 restricts `Bean` to JDK types.
- **Other tests' state.** `clearCache()` is global, but it only empties caches that refill on demand, so no tear-down is needed.

---

### Task 1: Class-loader regression test

**Files:**
- Create: `ognl/src/test/java/ognl/ClearCacheReleasesClassLoadersTest.java`

**Interfaces:**
- Consumes: `Ognl.createDefaultContext(Object, MemberAccess)`, `Ognl.getValue(String, OgnlContext, Object)`, `Ognl.setValue(String, OgnlContext, Object, Object)`, `OgnlRuntime.clearCache()`, test helper `new DefaultMemberAccess(false)` (public members only).
- Produces: nothing other tasks use.

- [ ] **Step 1: Write the test**

Structure:
- `public static class Bean`: a `String name` field with `getName()`/`setName(String)`, `String describe(String s)` returning `s`, and `List<String> getItems()` returning a new `ArrayList` holding `"a"`. Only JDK types.
- A private static `ThrowAwayLoader extends ClassLoader` whose parent is `ClassLoader.getPlatformClassLoader()`, with `Class<?> define(byte[])` defining `Bean.class.getName()`.
- Bean bytes are read with `getClass().getResourceAsStream("ClearCacheReleasesClassLoadersTest$Bean.class")`.
- Constant `LOADERS = 50`.

```java
@Test
void clearCacheReleasesEveryClassLoaderOgnlSaw() throws Exception {
    List<WeakReference<ClassLoader>> loaders = evaluateInThrowAwayLoaders(LOADERS);
    // evaluates on each instance: "name", setValue "name" = "x", "describe('y')", "items[0]"

    Introspector.flushCaches();
    collectGarbage(); // a few gc() rounds, no waiting for a condition
    assertTrue(held(loaders) > 0, "OGNL's caches should still hold the loaders before clearCache()");

    OgnlRuntime.clearCache();
    assertEquals(0, awaitReleased(loaders, Duration.ofSeconds(5)));
}
```

`awaitReleased` repeats `System.gc()`, a 50 ms sleep and a `held(...)` count until the count is 0 or the deadline passes, then returns the last count. Comment the `Introspector.flushCaches()` line with its one reason: the JDK keeps property descriptors in its own soft cache, which OGNL does not own.

- [ ] **Step 2: Run it; it passes against today's `main`**

Run: `./mvnw test -pl ognl -Dtest=ClearCacheReleasesClassLoadersTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `Tests run: 1, Failures: 0`. This is a regression guard, so it is green from the start. The next step proves it can fail.

- [ ] **Step 3: Prove it detects a missed cache, then revert**

Temporarily delete the line `clearActions.add(map::clear);` in `OgnlCache.newMap()` (`ognl/src/main/java/ognl/OgnlCache.java`), so the `PropertyResolution` maps survive `clear()`. Rerun the Step 2 command.
Expected: FAIL on the `assertEquals(0, ...)` with 50 loaders still held. Then restore the line with `git checkout ognl/src/main/java/ognl/OgnlCache.java` and confirm `git status` shows only the new test file.

- [ ] **Step 4: Commit**

```bash
git add ognl/src/test/java/ognl/ClearCacheReleasesClassLoadersTest.java
git commit -m "test: guard that clearCache() releases every class loader OGNL saw (#766)"
```
End the message with the attribution line from the session.

### Task 2: Document the lifetime policy

**Files:**
- Modify: `ognl/src/main/java/ognl/OgnlCache.java` (class Javadoc, lines 50-57)
- Modify: `ognl/src/main/java/ognl/OgnlRuntime.java` (`clearCache()` Javadoc, lines 386-395)
- Modify: `README.md` (FAQ list, after the "stricter invocation mode" entry)

**Interfaces:**
- Consumes: the test name from Task 1, for the commit message only.
- Produces: nothing.

- [ ] **Step 1: Javadoc on `OgnlCache`**

Add a paragraph to the class Javadoc: entries are never released on their own and live until `clear()`. Weak keys cannot release them, because each cached value references its key's class. Keep the existing two sentences unchanged.

- [ ] **Step 2: Javadoc on `OgnlRuntime.clearCache()`**

Add a paragraph between the description and the warning. With OGNL on a classpath shared by several applications, call this when an application is undeployed, so its class loader can be collected. With OGNL packaged inside the application (for example `WEB-INF/lib`), nothing is needed. The JDK's `java.beans.Introspector` keeps its own soft cache, which servlet containers flush on undeploy. Write it in this project's voice: plain, short sentences.

- [ ] **Step 3: README FAQ entry**

Add a ` - Does OGNL release cached classes on its own?` entry in the existing two-level list style. The answer says the same as Step 2 in two or three lines and links `OgnlRuntime.clearCache()` by name.

- [ ] **Step 4: Verify the build and Javadoc**

Run: `./mvnw -B verify -pl ognl`
Expected: `BUILD SUCCESS`, with no new Javadoc warnings for `OgnlCache` or `OgnlRuntime` (the `-javadoc.jar` is built in this module).

- [ ] **Step 5: Commit**

```bash
git add ognl/src/main/java/ognl/OgnlCache.java ognl/src/main/java/ognl/OgnlRuntime.java README.md
git commit -m "docs: state that cache entries live until clearCache() (#766)"
```

### After the tasks (main session, not the implementer)

- Code review of the branch, then `/security-review` per the PR guideline, then the PR. The body says `Closes #766`. Commits are `docs:`/`test:`, so this is not a release-note item.
- When the PR merges, GitHub closes #766. Post a comment on #766 with the two reasons from the spec ("Why no automatic policy") and the reopen condition, after Łukasz approves the text.
