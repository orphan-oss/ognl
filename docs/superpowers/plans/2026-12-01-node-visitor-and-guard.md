# Node Visitor and Node Guard Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give embedders a typed visitor over the OGNL AST and a per-context guard that OGNL enforces on a whole tree before any of it is evaluated.

**Architecture:** `NodeVisitor` has one `default visit` per AST class falling back to `visitNode`; every AST class overrides `Node.accept`. `NodeGuard` sits on `OgnlContext` beside `MemberAccess`; `SimpleNode.getValue`/`setValue`, the `Ognl` tree entry points and `OgnlRuntime.compileExpression` call one package-private helper that walks the tree, asks the guard for each node and remembers the approval on the nodes.

**Tech Stack:** Java 17 on `main`, Java 8 on `ognl-3-4-x`, JUnit 5, Maven wrapper.

**Spec:** `docs/superpowers/specs/2026-12-01-node-visitor-and-guard-design.md`

## Global Constraints

- Public methods of `Ognl` are stable API: add overloads, change no existing signature.
- `OgnlContext` keeps its existing constructors.
- A new method on `Node` must be a `default` method.
- With no guard installed, behaviour is exactly as today and the cost is one null test per node evaluation.
- No default guard, no predefined rule sets, no value-size, step or recursion limits.
- `NodeNotAllowedException` names the refused node's class and never contains the expression text.
- No code comments unless a line is load-bearing and looks optional. Javadoc on new public types only.
- Commits, PR titles and bodies describe the change as what it is: a new, opt-in API.
- Commits end with `Co-Authored-By: Claude Mythos 5.2 <noreply@anthropic.com>`; stage explicit paths, `git add … && git commit`.
- PRs are drafts, never pushed to `main` or `ognl-3-4-x` directly, and the release process is never run.
- 3.4.x: Java 8 (`JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-8.jdk/Contents/Home`), raw types, sources under `src/`, no `Builder`.
- Test command on `main`: `./mvnw -o test -pl ognl -Dtest='A,B' -Dsurefire.failIfNoSpecifiedTests=false` (commas, not `+`). Whole suite: `./mvnw -o test -pl ognl`; record the baseline count before Task 1 (0 failures, 3 skipped expected).
- Tests that need evaluation to reach a node use a non-null root (a chain on a null root returns early).

## Decisions this plan adds to the spec

1. **Approval storage:** `SimpleNode` gets `transient volatile NodeGuard<?> approvedBy`. The walk is two-pass (ask the guard for every node, then mark every node) and iterative (an `ArrayDeque`, no recursion).
2. **Where the walk starts:** at the topmost ancestor reached through `jjtGetParent()`, so a node evaluated directly still has its whole tree approved.
3. **`NodeGuard.isAllowed` declares no checked exception.** `NodeVisitorGuard.isAllowed` treats an `OgnlException` thrown by a `visit` method, and a `null` result, as a refusal.
4. **Fail closed covers inheritance too:** the expected guard of a context built through the builder provider is the explicit one, else the one carried by an `OgnlContext` passed as `initialContext`. If the built context does not carry it, `Ognl` throws `IllegalStateException`. (The spec required this only for an explicit guard.)
5. **The 46 `accept` overrides** are inserted as the last member of each class by a throwaway script kept in the scratchpad, not committed.

## Review Focus

- A tree first evaluated by two threads at once, with a guard that refuses it: neither thread evaluates any node. (Task 5)
- A guard whose `isAllowed` throws a `RuntimeException`: it propagates, nothing is evaluated, and no node is left marked approved. (Task 5)
- A parsed tree serialized after approval, with a guard that is not `Serializable`: serialization succeeds, and the deserialized tree is walked again. (Task 5)
- A very deep tree (hand-built, 100,000 nested nodes): the approval walk does not throw `StackOverflowError`. (Task 5)
- A tree approved by guard A, then compiled, then evaluated through `Ognl.getValue(tree, …)` under guard B that refuses it: refused, the compiled accessor does not run. (Task 6)

---

## Part A — visitor on `main` (branch `feature/node-visitor`, PR 1)

### Task 1: `NodeVisitor`, `Node.accept` and the guide section

**Files:**
- Create: `ognl/src/main/java/ognl/NodeVisitor.java`
- Modify: `ognl/src/main/java/ognl/Node.java`, all 46 `ognl/src/main/java/ognl/AST*.java`
- Modify: `docs/DeveloperGuide.md` (new `### Node Visitor` under `## Other API features`)
- Test: `ognl/src/test/java/ognl/NodeVisitorTest.java`

**Interfaces:**
- Produces:
  - `public interface NodeVisitor<C extends OgnlContext<C>, R, P>` with `R visitNode(Node<C> node, P data) throws OgnlException` (abstract) and `default R visit(ASTxxx<C> node, P data) throws OgnlException` for each of the 46 classes. `visit(ASTRootVarRef)` and `visit(ASTThisVarRef)` delegate to `visit((ASTVarRef<C>) node, data)`; the other 44 delegate to `visitNode`.
  - On `Node<C>`: `default <R, P> R accept(NodeVisitor<C, ? extends R, ? super P> visitor, P data) throws OgnlException { return visitor.visitNode(this, data); }`
  - In each `AST*` class: `@Override public <R, P> R accept(NodeVisitor<C, ? extends R, ? super P> visitor, P data) throws OgnlException { return visitor.visit(this, data); }`

- [ ] **Step 1: Write the failing tests** in `NodeVisitorTest`. The AST classes are discovered, not listed: take the directory of `ASTConst.class.getResource("ASTConst.class")`, keep `AST*.class`, load each, instantiate through its `(int)` constructor.
  - `everyAstClassIsDiscovered`: 46 classes found.
  - `acceptDispatchesToTheOverloadForExactlyThatClass`: for each class, call `accept` with a `java.lang.reflect.Proxy` implementing `NodeVisitor`; the first intercepted method is named `visit` and its first parameter type is exactly the node's class.
  - `visitorDeclaresAnOverloadForEveryAstClass`: `NodeVisitor.class.getMethod("visit", cls, Object.class)` exists for each class.
  - `visitorOverridingNothingReceivesEveryNodeInVisitNode`: an anonymous visitor implementing only `visitNode` is called there for each of the 46.
  - `ruleOnVarRefAlsoReceivesRootAndThis`: a visitor overriding only `visit(ASTVarRef)` gets `ASTVarRef`, `ASTRootVarRef`, `ASTThisVarRef` there and nothing else.
  - `dataAndResultPassThrough`: `accept(v, "x")` returns what the visitor returned and the visitor saw `"x"`.
  - `foreignNodeLandsInVisitNode`: a `Node` implemented through `Proxy` whose `accept` is invoked as the interface default (`InvocationHandler.invokeDefault` on 17; on Java 8 use a small abstract test class implementing `Node`) reaches `visitNode`.
- [ ] **Step 2: Run** `-Dtest='NodeVisitorTest'`. Expected: compilation failure, `NodeVisitor` not found.
- [ ] **Step 3: Implement** `NodeVisitor`, the `Node.accept` default, and the 46 overrides (decision 5).
- [ ] **Step 4: Run** `-Dtest='NodeVisitorTest'`. Expected: 7 tests pass.
- [ ] **Step 5: Write the guide section**: what the visitor is, that it does not traverse, the fallback rule including `ASTVarRef`, and one example (a visitor that collects the property names an expression reads, recursing through `jjtGetChild`). Put the example in `…/scratchpad/guide/VisitorExample.java`, compile it against `ognl/target/classes` with `javac`, and paste the compiled source. Expected: `javac` exits 0.
- [ ] **Step 6: Run the whole suite** `./mvnw -o test -pl ognl`. Expected: baseline + 7 run, 0 failures, 3 skipped.
- [ ] **Step 7: Commit** as `feat: add a visitor over the AST nodes` (source, test, guide) on `feature/node-visitor`.

### Task 2: Review and draft PR 1

- [ ] **Step 1:** Independent code review of `origin/main...HEAD` (fresh review agent, most capable model, given the diff and the spec, not a summary). Fix findings test-first; re-run the whole suite.
- [ ] **Step 2:** Run `/security-review`; read `SECURITY.md`. A real finding means stop, no PR.
- [ ] **Step 3:** Read `~/.claude/pr_guideline.md`, push `feature/node-visitor`, open a **draft** PR against `main` titled `feat: add a visitor over the AST nodes`. The body explains the fallback design and that the design document comes with it. Report the link as `[PR #N](https://github.com/orphan-oss/ognl/pull/N)`.

---

## Part B — guard on `main` (branch `feature/node-guard`, cut from `feature/node-visitor`, PR 2)

Work in a second worktree: `git worktree add .worktrees/node-guard -b feature/node-guard feature/node-visitor`.

### Task 3: Guard types

**Files:**
- Create: `ognl/src/main/java/ognl/NodeGuard.java`, `NodeTypeGuard.java`, `NodeVisitorGuard.java`, `NodeNotAllowedException.java`
- Test: `ognl/src/test/java/ognl/NodeGuardTypesTest.java`

**Interfaces:**
- Consumes: `NodeVisitor`, `Node.accept` (Task 1).
- Produces:
  - `public interface NodeGuard<C extends OgnlContext<C>> { boolean isAllowed(Node<C> node); }`
  - `public final class NodeTypeGuard<C extends OgnlContext<C>> implements NodeGuard<C>` with `static <C…> NodeTypeGuard<C> allowing(Class<? extends Node>... types)`, `allowing(Collection<Class<? extends Node>> types)`, and the same two `denying`. Exact-class matching; the set is copied and immutable; a `null` type is rejected with `NullPointerException`.
  - `public abstract class NodeVisitorGuard<C extends OgnlContext<C>> implements NodeGuard<C>, NodeVisitor<C, Boolean, Void>`: `isAllowed` per decision 3, `visitNode` returns `Boolean.TRUE`.
  - `public class NodeNotAllowedException extends OgnlException` with constructor `(Node<?> node)`, `Class<?> getNodeClass()`, message `"Node type not allowed: " + node.getClass().getName()`.

- [ ] **Step 1: Write the failing tests.** Nodes come from `Ognl.parseExpression`.
  - `allowListRefusesAnUnlistedType`: `allowing(ASTProperty.class, ASTChain.class)` allows the nodes of `a.b`, refuses the root of `1 + 2`.
  - `denyListRefusesAListedType`: `denying(ASTShiftLeft.class)` refuses the root of `1 << 2`, allows the root of `1 + 2`.
  - `matchingIsByExactClass`: `denying(ASTVarRef.class)` refuses `#a`, allows `#root` and `#this`.
  - `visitorGuardAllowsByDefault`; `visitorGuardTypedRule` (override `visit(ASTShiftLeft)` → `false`); `visitorGuardRuleInspectingChildren` (`visit(ASTList)` returns false when a child is an `ASTList`: `{1, 2}` allowed, `{1, {2}}` root refused).
  - `visitorGuardTreatsExceptionAndNullAsRefusal`.
  - `exceptionNamesTheClassAndNothingElse`: message equals `Node type not allowed: ognl.ASTCtor` for the root of `new int[9]`; `getNodeClass() == ASTCtor.class`.
- [ ] **Step 2: Run** `-Dtest='NodeGuardTypesTest'`. Expected: compilation failure.
- [ ] **Step 3: Implement** the four types.
- [ ] **Step 4: Run** again. Expected: 8 tests pass.
- [ ] **Step 5: Commit** `feat: add NodeGuard with type-set and visitor-based implementations`.

### Task 4: Carrying the guard on the context

**Files:**
- Modify: `ognl/src/main/java/ognl/OgnlContext.java` (field, constructor, getter, `Builder`), `ognl/src/main/java/ognl/Ognl.java` (overloads, provider, fail-closed check)
- Test: `ognl/src/test/java/ognl/NodeGuardContextTest.java`

Reference: an earlier local prototype did the same plumbing for another policy, with tests. Take it over with the names changed; the fail-closed check is new.

**Interfaces:**
- Consumes: `NodeGuard` (Task 3).
- Produces:
  - `OgnlContext(MemberAccess<C>, ClassResolver<C>, TypeConverter<C>, Map<String, Object> initialContext, NodeGuard<C> nodeGuard)`; the existing 4-argument constructor delegates with `null`. When `nodeGuard` is null and `initialContext` is an `OgnlContext`, the new context takes that context's guard.
  - `public NodeGuard<C> getNodeGuard()` on `OgnlContext`; `Builder.withNodeGuard(NodeGuard<C>)` and `Builder.getNodeGuard()`.
  - `Ognl.createDefaultContext(Object root, MemberAccess<C>, ClassResolver<C>, TypeConverter<C>, NodeGuard<C>)` and `Ognl.addDefaultContext(Object root, MemberAccess<C>, ClassResolver<C>, TypeConverter<C>, Map<String, Object> initialContext, NodeGuard<C>)`. The existing 5-argument `addDefaultContext` delegates with `null`. The builder is always given `.withNodeGuard(nodeGuard)`, null included. The default provider passes `b.getNodeGuard()` to the constructor. After `build()`: decision 4.

- [ ] **Step 1: Write the failing tests** (`@AfterEach` resets with `Ognl.withBuilderProvider(null)`).
  - `noGuardByDefault`; `createDefaultContextInstallsTheGuard`; `builderInstallsTheGuard`.
  - `derivedContextInherits`: one test per derivation path — the 5-argument and 6-argument `addDefaultContext` with a guarded context as `initialContext`, the 3 shorter `addDefaultContext(root, …, context)` overloads, and `new OgnlContext(ma, cr, tc, guarded)`.
  - `subclassUsingTheOldConstructorInherits`.
  - `withRootKeepsTheGuard`: `guarded.withRoot(x).getNodeGuard()` is the same guard.
  - `explicitGuardReplacesTheInheritedOne`.
  - `sharedBuilderDoesNotKeepTheGuard`: with a shared provider, a guarded call followed by an unguarded one yields `getNodeGuard() == null`.
  - `providerThatIgnoresTheGuardThrows`: provider `b -> new OgnlContext<>(b.getMemberAccess(), null, null)`; the 6-argument overload with a guard throws `IllegalStateException`.
  - `providerThatDropsAnInheritedGuardThrows`: same provider, guarded `initialContext`, no explicit guard.
  - `providerThatIgnoresNothingToIgnoreStillWorks`: same provider, no guard anywhere, returns a context.
- [ ] **Step 2: Run** `-Dtest='NodeGuardContextTest'`. Expected: compilation failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `-Dtest='NodeGuardContextTest,OgnlContextTest*,*Context*Test'`. Expected: all pass.
- [ ] **Step 5: Commit** `feat: carry a NodeGuard on OgnlContext and inherit it in derived contexts`.

### Task 5: Enforcement in interpreted evaluation

**Files:**
- Create: `ognl/src/main/java/ognl/NodeApproval.java` (package-private, final, static only)
- Modify: `ognl/src/main/java/ognl/SimpleNode.java` (`approvedBy` field; first statements of `getValue` and `setValue`)
- Test: `ognl/src/test/java/ognl/NodeGuardEnforcementTest.java`

**Interfaces:**
- Consumes: `OgnlContext.getNodeGuard()` (Task 4), `NodeNotAllowedException` (Task 3).
- Produces: `static <C extends OgnlContext<C>> void NodeApproval.require(Node<C> node, C context) throws NodeNotAllowedException`. No-op when the context has no guard or `node` is a `SimpleNode` whose `approvedBy` is that guard instance. Otherwise decisions 1 and 2: climb to the topmost ancestor, collect every node iteratively, ask the guard for each, throw on the first refusal, and only then mark every `SimpleNode` collected. A node that is not a `SimpleNode` is asked about but cannot be marked.
- In `SimpleNode.getValue`/`setValue`, before anything else: `NodeGuard<C> guard = context.getNodeGuard(); if (guard != null && approvedBy != guard) NodeApproval.require(this, context);`

- [ ] **Step 1: Write the failing tests.** Helpers: a context with `NodeTypeGuard.denying(ASTCtor.class)`, a counting guard wrapping another, a root object with a `list` property.
  - `wholeTreeIsRefusedBeforeAnythingRuns`: `#seen = 1, (false ? new int[9] : 1)` throws `NodeNotAllowedException`, and `context.get("seen")` is null.
  - `allowedExpressionEvaluates`: `1 + 2` is 3 under the same guard.
  - `noGuardMeansNoCheck`: `new int[9]` evaluates in a plain context.
  - One refusal test per entry, all with `ASTCtor` denied: `Ognl.getValue(String, …)`; `Ognl.setValue(String, …)` with `list[new int[1].length]`; `Ognl.getValue(tree, …)`; direct `node.getValue(context, root)`; direct evaluation of a **child** node of a refused tree (`tree.jjtGetChild(1).getValue`); `ASTEval` on a run-time string (`#e = "new int[9]", (#e)(#root)`, where the outer tree contains no `ASTCtor`); a node from a variable (`context.put("n", Ognl.parseExpression("new int[9]"))` then `#n(#root)`); a lambda defined and called (`#f = :[new int[9]], #f(1)`), with `seen` unset; projection `list.{new int[1]}`; selection `list.{? new int[1].length == 1}`.
  - `approvalIsRemembered`: the counting guard is asked once per node (count equals the number of nodes) after three evaluations of one tree.
  - `aDifferentGuardInstanceWalksAgain`.
  - `lambdaCallDoesNotWalkAgain`: `#f = :[#this + 1], #f(1), #f(2)` asks the guard once per node.
  - `guardThrowingLeavesNothingApproved`: a guard that throws `IllegalStateException` on its third call; the exception propagates; a second evaluation asks again from the first node.
  - `concurrentFirstEvaluationOfARefusedTree`: 8 threads released by a `CountDownLatch` evaluate `#seen = 1, new int[9]` on one shared tree; all 8 get `NodeNotAllowedException`, `seen` is never set in any of the 8 contexts.
  - `approvedTreeSerializesWithANonSerializableGuard`: serialize and deserialize the tree; the copy evaluated under the counting guard is asked again.
  - `deepTreeDoesNotOverflowTheWalk`: 100,000 `ASTNot` nodes chained by `jjtAddChild`/`jjtSetParent` over an `ASTConst`; `NodeApproval.require` on the deepest node returns normally and the guard was asked 100,001 times.
- [ ] **Step 2: Run** `-Dtest='NodeGuardEnforcementTest'`. Expected: compilation failure (`NodeApproval`), then, with an empty stub, the refusal tests fail with "expected NodeNotAllowedException".
- [ ] **Step 3: Implement** `NodeApproval.require` and the two `SimpleNode` hooks.
- [ ] **Step 4: Run** again. Expected: all pass.
- [ ] **Step 5: Run the whole suite.** Expected: 0 failures, 3 skipped.
- [ ] **Step 6: Commit** `feat: approve a whole tree with the context's NodeGuard before evaluating it`.

### Task 6: `Ognl` tree entry points and compilation

**Files:**
- Modify: `ognl/src/main/java/ognl/Ognl.java` (`getValue(Object tree, C, Object, Class<?>)`, `setValue(Object tree, C, Object, Object)`, `isConstant(Object tree, C)`, `isSimpleProperty(Object tree, C)`, `isSimpleNavigationChain(Object tree, C)`), `ognl/src/main/java/ognl/OgnlRuntime.java` (`compileExpression(C, Node<C>, Object)`)
- Test: `ognl/src/test/java/ognl/NodeGuardEntryPointsTest.java`

**Interfaces:**
- Consumes: `NodeApproval.require` (Task 5). Each listed method calls it as its first statement on the tree it was given.

- [ ] **Step 1: Write the failing tests**, `ASTCtor` denied unless stated.
  - `treeCompiledWithoutAGuardIsRefusedOnGet`: `Ognl.compileExpression(plainContext, root, "new int[9]")`, assert `tree.getAccessor() != null`, then `Ognl.getValue(tree, guardedContext, root)` throws.
  - `treeCompiledWithoutAGuardIsRefusedOnSet`: the same for a settable expression containing an `ASTCtor` (`list[new int[1].length]`) and `Ognl.setValue(tree, …)`.
  - `treeCompiledUnderOneGuardIsRefusedUnderAnother`: compiled in a context whose guard allows everything, evaluated under the denying guard.
  - `compileExpressionIsRefused`: `Ognl.compileExpression(guardedContext, root, "new int[9]")` throws `NodeNotAllowedException` and the returned-or-parsed node has no accessor (parse separately and call `OgnlRuntime.compileExpression`).
  - `isConstantIsGuarded`, `isSimplePropertyIsGuarded`, `isSimpleNavigationChainIsGuarded`: each with a tree and with a string, `ASTStaticField` denied and the expression `@java.lang.Integer@MAX_VALUE`; each throws.
  - `allowedTreeStillUsesItsAccessor`: a compiled `list.size()` evaluates to the right value under a guard that allows it.
- [ ] **Step 2: Run** `-Dtest='NodeGuardEntryPointsTest'`. Expected: the refusal tests fail (value returned instead of exception); the last test passes.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** again, then the whole suite. Expected: 0 failures, 3 skipped.
- [ ] **Step 5: Commit** `feat: enforce the NodeGuard on compiled trees and the Ognl tree predicates`.

### Task 7: `SECURITY.md` and the Developer Guide

**Files:**
- Modify: `SECURITY.md` (`## Security model`, lines 15-44), `docs/DeveloperGuide.md` (new `### Node Guard` after `### Node Visitor`)

- [ ] **Step 1: `SECURITY.md`**, the four edits of the spec's `SECURITY.md` section, in its words: the guard in the model; "a construct the installed guard refuses is evaluated anyway, in interpreted mode or through `compileExpression`" as a vulnerability; the resource item narrowed to "crashes or loops while parsing attacker-controlled input in a way `expressionMaxLength` does not prevent"; and under what is not one, time or memory consumed by an allowed construct, and getting around a guard while `MemberAccess` lets the expression call methods on `ognl.*` objects.
- [ ] **Step 2: Guide section**: installing (`createDefaultContext` overload and `Builder.withNodeGuard`), allow-list and deny-list with the exact-class note, a typed rule (`NodeVisitorGuard` refusing a list inside a list), an example allow-list for plain property navigation (`ASTProperty`, `ASTChain`, `ASTConst`), inheritance and explicit replacement, the custom-provider exception, and the five known edges of the spec. Examples go to `…/scratchpad/guide/GuardExamples.java` and are compiled with `javac` against `ognl/target/classes` before pasting. Expected: `javac` exits 0, and running its `main` prints the refusals the guide claims.
- [ ] **Step 3: Commit** `docs: describe the node guard and its place in the security model`.

### Task 8: Review and draft PR 2

- [ ] **Step 1:** Independent code review of `feature/node-visitor...HEAD` with the spec, this plan's Review Focus and its five decisions. Critical and important findings: one fix pass, each fix test-first, whole suite green.
- [ ] **Step 2:** `/security-review`. A real finding means stop, no PR.
- [ ] **Step 3:** Push `feature/node-guard`, open a **draft** PR with base `feature/node-visitor`, titled `feat: add a node guard to restrict the constructs an expression may use`. The body states the enforcement rule, the known edges and the `SECURITY.md` change.

---

## Part C — `ognl-3-4-x`

### Task 9: Port the visitor (branch `feature/node-visitor-3.4.x`)

Worktree: `git worktree add .worktrees/node-visitor-3.4.x -b feature/node-visitor-3.4.x origin/ognl-3-4-x`.

**Interfaces:** as Task 1 without `C`: `NodeVisitor<R, P>`, `visitNode(Node node, P data)`, `visit(ASTxxx node, P data)`, `Node.accept(NodeVisitor<? extends R, ? super P> visitor, P data)`.

- [ ] **Step 1:** Bring `NodeVisitorTest` over (`git show feature/node-visitor:ognl/src/test/java/ognl/NodeVisitorTest.java > src/test/java/ognl/NodeVisitorTest.java`), make it raw-typed and Java 8 (no `var`, no `invokeDefault`). Run `JAVA_HOME=… ./mvnw -o test -Dtest='NodeVisitorTest' -Dsurefire.failIfNoSpecifiedTests=false`. Expected: compilation failure.
- [ ] **Step 2:** Add `NodeVisitor`, the `Node.accept` default and the 46 overrides with the script of decision 5, raw-typed. Guide section copied by hand, example recompiled on Java 8.
- [ ] **Step 3:** Run the test, then the whole suite on Temurin 8. Expected: 0 failures.
- [ ] **Step 4:** Commit `feat: add a visitor over the AST nodes`.

### Task 10: Port the guard (branch `feature/node-guard-3.4.x`, cut from Task 9's branch)

**Interfaces:** as Tasks 3–6, raw-typed. Context: `OgnlContext(MemberAccess, ClassResolver, TypeConverter, OgnlContext initialContext, NodeGuard nodeGuard)`, `getNodeGuard()`; `Ognl.createDefaultContext(Object, MemberAccess, ClassResolver, TypeConverter, NodeGuard)` and `Ognl.addDefaultContext(Object, MemberAccess, ClassResolver, TypeConverter, OgnlContext, NodeGuard)`. There is no builder provider on 3.4.x, so the builder tests and the fail-closed check do not apply.

- [ ] **Step 1:** Port commit by commit, tests first each time: `git format-patch <Task 3 base>..<Task 6 head> -- ognl/src | git am -3 -p2`, resolve to raw types, drop the builder parts. Before porting Task 5, read `SimpleNode.getValue`/`setValue` and `Ognl.getValue`/`setValue(tree, …)` on this branch and confirm the accessor shortcut and the `final` modifiers are as on `main`; if 3.4.x differs (see the #476 divergence note), the tests decide.
- [ ] **Step 2:** `SECURITY.md` and the guide section by hand (root files are not covered by the patch).
- [ ] **Step 3:** After each commit: the four `NodeGuard*Test` classes, then the whole suite, on Temurin 8. Expected: 0 failures. The legacy suite on this branch also runs compiled mode; a failure there that `main` did not show is examined, not skipped.

### Task 11: Review and draft PRs for 3.4.x

- [ ] **Step 1:** Independent code review of each branch against its base.
- [ ] **Step 2:** `/security-review` scoped to `origin/ognl-3-4-x...HEAD`.
- [ ] **Step 3:** Push both branches; draft PRs against `ognl-3-4-x` (visitor) and against `feature/node-visitor-3.4.x` (guard), titles as on `main` with a `[3.4.x]` prefix. Sonar compares 3.4.x PRs against `main`; a gate failure on pre-existing code is reported, not refactored.

---

## Not in this plan

- Releasing 3.4.18 or a 3.5.0 beta.
- Adopting the guard in Apache Struts.
