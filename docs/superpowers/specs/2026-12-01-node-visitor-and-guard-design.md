# Node visitor and node guard — design

Status: approved 2026-12-01
Date: 2026-12-01

## Intent

OGNL is an expression language. What an allowed construct costs — a large array, a long shift, a
deeply nested projection — is the responsibility of the application that lets the expression run,
the same way it would be in any programming language. OGNL does not try to bound it.

What OGNL owes an embedder is a way to decide **which constructs an expression may contain at
all**. Apache Struts already does this for itself by walking the parsed tree and comparing node
class names (`struts.ognl.excludedNodeTypes`). This design moves that capability into OGNL, in two
steps:

1. A **visitor** over the AST, so rules about nodes are written against types.
2. A **node guard**: a policy on the `OgnlContext` that OGNL enforces on a whole tree before any
   of it is evaluated.

Both ship on `main` (3.5.0) and `ognl-3-4-x` (3.4.18), opt-in.

## Goals

- A typed visitor over all AST node classes that does not break its implementers when a node
  class is added.
- A guard an embedder installs per context, configures by node type as an allow-list or a
  deny-list, and extends with typed rules ("no list inside a list", "`new T[n]` only with a small
  constant").
- Enforcement on the whole tree before evaluation starts, for every way a tree gets evaluated:
  the `Ognl` entry points, direct `Node.getValue` / `setValue`, a string or node evaluated by
  `ASTEval`, a lambda, and compilation.
- With no guard installed, behaviour is exactly as today and the cost is one null test per node
  evaluation.
- `SECURITY.md` states the boundary: a blocked construct that is evaluated anyway is a
  vulnerability; what an allowed construct costs is not.

## Non-goals

- Limits on the size of values, on evaluation steps or on recursion. A prototype of value-size
  limits was built first and is not shipped; see Approaches.
- A default guard. Nothing is blocked unless the application installs one.
- Predefined rule sets ("navigation only"). The Developer Guide shows one as an example.
- Rewriting `SimpleNode.toString()` or the `isChain` / `isSequence` / `isEvalChain` predicates on
  top of the visitor.
- Adopting the guard in Apache Struts. That follows the 3.4.18 release as separate work.

## Anti-goals

- A guard whose answer depends on which branch of an expression ran. The expression is accepted
  or refused as a whole.
- A visitor interface that every node-class addition breaks, as in commons-ognl.
- Any claim, in code or documentation, that the guard makes evaluation resource-safe.

## Constraints

- Public methods of `Ognl` are stable API: add overloads, change no existing signature.
- `OgnlContext` keeps its existing constructors.
- `Node` is a public interface; a new method on it must be a `default` method so other
  implementations keep compiling.
- 3.4.x: Java 8, non-generic `Node` and `OgnlContext`, sources under `src/`, no context builder.
  Default interface methods are available.
- All 46 `AST*` classes are hand-maintained in the source root on both branches.

## Approaches

For **what to give embedders**:

1. **Block constructs by node, enforced on the tree (chosen).** Decided by Łukasz on 2026-12-01
   after the value-size approach was prototyped and reviewed: a language with assignment,
   projection and lambdas repeats cheap operations, so capping each value bounds nothing.
2. **Cap the size of values an expression creates.** Implemented and rejected, see above.
3. **Extend `MemberAccess`.** Rejected earlier: it is keyed on `Member`.

For **when the guard is asked**:

1. **Whole tree, before anything runs (chosen).** Covers compiled mode, and an expression is
   refused regardless of which branch would have run.
2. **Each node as it is evaluated.** Rejected: a blocked construct in a branch not taken passes,
   and compiled accessors skip it.

For **how rules are written**:

1. **A visitor with a fallback method (chosen).** Proposed by Łukasz from commons-ognl, which has
   `NodeVisitor<R, P>` with one abstract `visit` per node class and `Node.accept`. Taken with two
   changes: every typed `visit` is a `default` method delegating to one generic method, and a base
   class for guard rules is shipped.
2. **Class-name sets only**, as Struts does. Kept as the simple shipped guard, but not sufficient
   for rules that look at a node's children.

## Design — part 1: the visitor

### `NodeVisitor`

`ognl.NodeVisitor<C, R, P>` on `main` (`C` the context type as in `Node<C>`, `R` the result, `P` a
pass-through argument); `NodeVisitor<R, P>` on 3.4.x.

- One generic method, the only abstract one: `R visitNode(Node<C> node, P data) throws OgnlException`.
- One `default R visit(ASTxxx<C> node, P data) throws OgnlException` per AST class, 46 on `main`.
  Each delegates to the `visit` of its nearest AST superclass when it has one, and to `visitNode`
  otherwise. Today that matters for `ASTRootVarRef` and `ASTThisVarRef`, which extend
  `ASTVarRef`: a rule written for `ASTVarRef` also catches `#root` and `#this` unless the
  implementer overrides the more specific method.

An implementer overrides the node types it cares about and handles the rest in `visitNode`. A node
class added later gets a new default method and breaks nobody.

### `Node.accept`

`<R, P> R accept(NodeVisitor<C, ? extends R, ? super P> visitor, P data) throws OgnlException`

- On the `Node` interface as a `default` method that calls `visitor.visitNode(this, data)`.
- Overridden in each `AST*` class as `return visitor.visit(this, data);`.

The visitor does not traverse. A visitor that wants the children calls `jjtGetChild(i).accept(...)`
itself; `Node` already exposes the children publicly.

### Tests

- For every concrete `AST*` class found in the `ognl` package: `accept` dispatches to the `visit`
  overload for exactly that class, and an overload that is not overridden falls back to the
  superclass overload or to `visitNode` as described above. The test enumerates the classes rather than listing them, so a
  node class added without an `accept` override fails it.
- A visitor that overrides nothing receives every node in `visitNode`.
- A third-party `Node` implementation without `accept` lands in `visitNode`.

## Design — part 2: the guard

### The policy

`ognl.NodeGuard<C>`: one method, `boolean isAllowed(Node<C> node)`.

- It takes no context. The answer must depend only on the node (its type, its children, its
  parent), never on evaluation state, because OGNL remembers an approval.
- OGNL does the walking; the guard is asked once for every node of a tree.

Shipped implementations:

- **`NodeTypeGuard`** — configured with a set of node classes, as an allow-list
  (`NodeTypeGuard.allowing(...)`: everything else is refused, including node classes added to OGNL
  later) or a deny-list (`NodeTypeGuard.denying(...)`: everything else is allowed). Matching is by
  exact class, as in Struts' `excludedNodeTypes`: denying `ASTVarRef` does not deny `ASTRootVarRef`.
  The Javadoc says so.
- **`NodeVisitorGuard`** — an abstract base that implements both `NodeGuard` and
  `NodeVisitor<C, Boolean, Void>`: `isAllowed(node)` is `node.accept(this, null)`, and `visitNode`
  returns `true`. An embedder overrides `visit(ASTShiftLeft)` to return `false`, or
  `visit(ASTList)` to look at the children.

### Refusal

`ognl.NodeNotAllowedException extends OgnlException`, naming the refused node's class. The message
does not include the expression text.

### Installing it

On the `OgnlContext`, in the same way as `MemberAccess`:

- a nullable field with a getter, one new constructor that takes it, `Builder.withNodeGuard` on
  `main`, and `Ognl.createDefaultContext` / `addDefaultContext` overloads;
- a context built from another context (passed as `initialContext`) **inherits** its guard when
  none is passed. This lives in the constructor so every existing derivation path, the deprecated
  ones included, keeps the guard. Passing a different guard explicitly replaces the inherited one:
  that is the application's own Java code choosing a policy, not something an expression can do.
  Passing `null` means "none given" and therefore inherits;
- the shared builder from `Ognl.withBuilderProvider` is always given the guard explicitly, `null`
  included, so one call's guard does not leak into the next;
- **fail closed on a custom builder provider.** A provider written before this change constructs
  the context itself and never reads `Builder.getNodeGuard()`. The `Ognl` overloads that were given
  a guard check that the context they got back carries it, and throw `IllegalStateException`
  otherwise, instead of returning an unguarded context.

The plumbing was written once for the prototype mentioned under Approaches, with tests, and can be
taken over with the names changed; the fail-closed check is new.

### Enforcement

When a guard is installed, **no node of a tree is evaluated before every node of that tree has
been approved by that guard**.

- `SimpleNode.getValue` and `SimpleNode.setValue` are `final` and are the path interpreted
  evaluation takes: the top-level tree, sub-expressions, a node evaluated by `ASTEval` (whether it
  was parsed from a string at run time or came out of a variable), a lambda body, and direct calls
  to the `Node` API. Before evaluating, a node that is not yet approved for the context's guard has
  its whole tree walked: the guard is asked for each node, and the first refusal throws.
- An approval is remembered per node for the guard **instance** that gave it, so a cached tree is
  walked once and a lambda call does not walk again. The marker is transient and is not part of
  serialization. A tree used alternately with two guards is simply walked again.
- **Every `Ognl` method that takes a tree and a context approves the tree first**, before doing
  anything else with it. This is needed because not all of them reach `SimpleNode.getValue`:
  - `Ognl.getValue(tree, context, root, …)` and `Ognl.setValue(tree, context, root, value)` call
    the node's compiled accessor directly when it has one (`Ognl.java:477-478`, `:644-645`), so a
    tree compiled earlier, without a guard or under another one, would otherwise run unasked;
  - `Ognl.isConstant`, `isSimpleProperty` and `isSimpleNavigationChain` run node code that can,
    for instance, resolve a class (`ASTStaticField.isNodeConstant`).
- `OgnlRuntime.compileExpression` approves the tree with the context's guard before handing it to
  the compiler, because compilation does not go through `getValue`.

A lambda `:[ … ]` is an `ASTConst` whose body is both its value and its child 0, so walking
children reaches it.

### Known edges, to be documented

- **An `ExpressionAccessor` used directly is outside the guard.**
  `Ognl.getValue(ExpressionAccessor, …)` and `setValue(ExpressionAccessor, …)` take no tree and run
  generated code, which does not consult the guard of the context it is given. (Where the compiler
  fell back to interpretation, the accessor calls the node and the guard is consulted after all;
  that is not to be relied on.) Evaluating through the tree overloads is always guarded.
- **The source-generation methods of a node are outside the guard.** `toGetSourceString` and
  `toSetSourceString` evaluate parts of the expression. `ExpressionCompiler.compileExpression`
  approves the tree before calling them; other callers use the public
  `OgnlRuntime.requireAllowed(context, node)` first. (Added after review.)
- **The guard relies on `MemberAccess` keeping expressions away from OGNL's own classes.** `Node`
  and the AST classes have public mutators (`jjtAddChild`, `ASTConst.setValue`), and a lambda hands
  its body node to the expression as a value. With a `MemberAccess` that lets an expression call
  methods on `ognl.*` objects, the expression can change a tree after the guard approved it, and a
  rule that looked at a node's children no longer holds. A guard is meaningful only together with
  a `MemberAccess` that denies the `ognl` package, as Apache Struts' does. Consistent with the
  rest of the security model: a permissive `MemberAccess` already grants everything public.
- **A guard must be deterministic.** One that answers differently for the same node over time is
  not supported, because approvals are remembered.
- **Enforcement lives in `SimpleNode`.** A `Node` implementation that does not extend it is
  outside it.
- **The guard is not a resource limit.** An allowed construct can still allocate or loop as much as
  the expression asks.

### `SECURITY.md`

- Security model: add the node guard as the way to restrict which constructs an expression may
  use, beside `MemberAccess` for which members it may touch.
- "What counts as a vulnerability": a construct the installed guard refuses is evaluated anyway,
  in interpreted mode or through `compileExpression`.
- Replace the current item "OGNL crashes, loops or exhausts resources on attacker-controlled input
  in a way `expressionMaxLength` does not prevent" with: OGNL crashes or loops while **parsing**
  attacker-controlled input in a way `expressionMaxLength` does not prevent.
- "What does not": time or memory consumed by evaluating a construct the application allows
  (applications that evaluate untrusted expressions should restrict the language with a node
  guard); and getting around a node guard while the `MemberAccess` lets the expression call
  methods on `ognl.*` objects.

### Documentation

`docs/DeveloperGuide.md`: a "Node Visitor" section and a "Node Guard" section — installing,
allow-list and deny-list, a typed rule, an example allow-list for plain property navigation,
inheritance, and the known edges. Every code example is compiled before it is committed.

### Tests

- `NodeTypeGuard`: allow-list refuses an unlisted type; deny-list refuses a listed one; exact-class
  matching.
- `NodeVisitorGuard`: a typed rule on one node type; a rule that inspects children.
- Whole-tree semantics: `false ? new int[9] : 1` is refused with `ASTCtor` blocked, and nothing is
  evaluated first (a preceding assignment in a sequence has not happened).
- Every entry: `Ognl.getValue` and `setValue` with a tree and with a string; the same with a tree
  that was compiled beforehand without a guard; `Ognl.isConstant`, `isSimpleProperty` and
  `isSimpleNavigationChain`; direct `Node.getValue`; a string evaluated at run time by `ASTEval`; a node taken from a variable; a
  lambda defined and called; projection and selection bodies; `Ognl.compileExpression`.
- Remembered approval: the guard is asked once per node across repeated evaluations of one tree,
  and again after a different guard instance was used.
- Context plumbing: installation, inheritance through every derivation path, explicit override,
  the shared builder, and a custom builder provider that ignores the guard (must throw).
- No guard installed: the existing suite is unchanged.

## Delivery

Public pull requests, neutral wording, drafts.

1. PR 1 against `main`: the visitor (part 1).
2. PR 2 against `main`, on top of PR 1: the guard (part 2) with `SECURITY.md` and the guide.
3. The same two against `ognl-3-4-x`.
4. Released in 3.4.18 and the next 3.5.0 beta; Struts adoption afterwards.

This document travels with PR 1.

## Left to the builder

- Names of parameters and private helpers, Javadoc wording.
- How the approval is stored on `SimpleNode`, as long as the enforcement rule above holds, a
  second evaluation of an approved tree asks the guard nothing, and concurrent evaluation of a
  shared tree is safe.
- Whether the tree walk is written as a visitor or as a plain loop over children.
- On 3.4.x: the raw-typed signatures, and which `Ognl` overloads carry the guard there.
