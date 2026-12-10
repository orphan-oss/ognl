# Cache lifetime: entries live until `clearCache()` (#766)

## Intent

Finish #686. Part 1 made `OgnlCache` the single owner of every cache. #766 asked for a lifetime
policy on top. No deployment needs one, so the goal is to settle the policy as *explicit clearing*,
guard it with a test, document it and close #766 with the reasoning.

## Why no automatic policy

- **Weak keys release nothing.** Every cached value (`Method`, `Field`, `PropertyDescriptor`,
  `Constructor`, `MethodList`) strongly references its declaring class, so a weak-key map pins its
  own keys. Java has no ephemerons. Soft values release only under memory pressure, so a test
  cannot show the release deterministically. A bound caps growth but leaves a dead loader's entries
  in place until traffic evicts them. Several keys are not classes at all (`Method`, `Constructor`,
  `DeclaredMethodCacheEntry`, `GenericMethodParameterTypeCacheEntry`).
- **The standard packaging does not leak.** With OGNL in `WEB-INF/lib`, `OgnlRuntime`'s static
  caches live in the webapp's loader and are collected together with it. Retention only happens with
  OGNL on a classpath shared by several webapps, and nobody has reported that deployment.
- `ClassValue` stays ruled out, as #766 says (JDK-8136353 pins OGNL's own loader in the
  `WEB-INF/lib` case).

## Approaches

- **A. Explicit clearing, guarded by a test and documented (chosen).** No production change and no
  hot-path cost. It closes the real gap: nothing stops a future cache from slipping past `clear()`.
- B. `clearCache(ClassLoader)`, a targeted release. It needs a key-to-loader mapping for every cache
  kind and adds public API nobody asked for. `clearCache()` already releases everything and the
  caches refill cheaply.
- C. An opt-in soft or bounded policy through a pluggable cache factory. The `newMap()` maps and the
  handler registries bypass `cacheFactory`. It needs CI JMH runs and a test that forces memory
  pressure. It is the most work, for no user.

## Design

1. **Regression test** in `ognl/src/test/java/ognl/` (name is the builder's call). It loads the same
   bean class in N throw-away loaders whose parent is the platform loader, and on each instance it
   evaluates a property read, a property write, a method call and an indexed property. It then drops
   every reference, and:
   - calls `java.beans.Introspector.flushCaches()` and asserts that loaders are still held. This shows
     the test can detect retention by OGNL;
   - calls `OgnlRuntime.clearCache()` and asserts that 0 loaders are held.

   It waits for the collector with a bounded loop over `System.gc()` and the weak references (a few
   seconds at most), never with a single `gc()` call.
2. **Javadoc** on `OgnlCache` and `OgnlRuntime.clearCache()`: entries live until `clearCache()`. With
   OGNL on a classpath shared across applications, call it when an application is undeployed. With
   OGNL packaged inside the application, nothing is needed.
3. **README**: one short paragraph saying the same, next to the existing cache or configuration text.
4. **Close #766** with a comment that gives the two reasons above and links the PR. Reopen it if a
   shared-classpath user turns up, with their deployment as the measure for B or C.

## Found while checking the design

A probe on today's `main` (JDK 21) evaluated `name` on 50 throw-away loaders, then called
`clearCache()`, and all 50 loaders were still held. The cause is the JDK's own `java.beans.Introspector`
cache, which OGNL fills through `PropertyDescriptorCacheEntryFactory`, not anything in OGNL.
`Introspector.flushCaches()` or memory pressure releases them: the retention is soft, not a leak.
Method calls alone (`describe('y')`) are released by `clearCache()` without help. That is why the test
flushes the Introspector itself. The docs may mention that containers such as Tomcat already flush it on
undeploy. Whether `clearCache()` should call `Introspector.flushCaches()` is out of scope: it is a global
JDK cache that other libraries share.

## Scope

- `main` only. 3.4.x got part 1 in #762, but this change adds no behaviour, so a backport is optional
  and left for later.
- Not in scope: #686's remaining method-cache move (Alex's PR). The test must pass both before and
  after that PR, because `register(Runnable)` still clears those three caches.

## Left to the builder

The test's class and method names, N (50 as in #684, or fewer if runtime matters), the exact Javadoc
and README wording, and where in the README the paragraph sits.
