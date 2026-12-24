# Security Policy

## Supported Versions

Use only the supported versions

| Version | Supported          |
| ------- | ------------------ |
| 3.4.x   | :white_check_mark: |
| 3.3.x   | :white_check_mark: |
| 3.2.x   | :x:                |
| 3.1.x   | :x:                |
| 3.0.x   | :x:                |

3.3.x is supported until 2027-06-30, for applications that can't move to 3.4.x yet, such as those on Apache Struts 6.x.
`NodeGuard`, described below, is available from 3.4.18 and not on 3.3.x, where `MemberAccess` is the only control.

## Security model

OGNL evaluates expressions with the privileges of the application that embeds it. The only access-control
mechanism OGNL offers is the `MemberAccess` implementation the application installs in its `OgnlContext`.
It is consulted for every property, method and constructor access with the target, the member and the context,
so it is the one place that can decide what an expression may touch. Applications that evaluate untrusted
expressions must install a restrictive `MemberAccess`, as Apache Struts does with its `SecurityMemberAccess`.

Which language constructs an expression may use at all (constructors, method calls, assignments, lambdas,
shifts, list literals and so on) is decided by a second, optional policy: the `NodeGuard` the application
installs in its `OgnlContext`. OGNL asks it about every node of a parsed expression before any part of that
expression is evaluated or compiled, and refuses the whole expression when one node is not allowed. Text that
an expression parses at run time (`(#text)(#root)`) is a parsed expression of its own, checked the same way
when it is evaluated. OGNL installs no guard by default. A node guard complements `MemberAccess` and does not
replace it: it relies on a `MemberAccess` that keeps expressions away from the classes of the `ognl` package,
because the nodes of a parsed expression are ordinary mutable objects.

OGNL is an expression language, and it does not limit the time or memory an expression consumes. A construct
the application allows can allocate, compute or loop as much as the expression asks for.
`expressionMaxLength` limits the length of the text handed to the parser and nothing else. Applications that
evaluate untrusted expressions should restrict the language to the constructs they need with a `NodeGuard`.

`Ognl.createDefaultContext` and `DefaultMemberAccess` allow every public member. They are meant for trusted
expressions and are not a sandbox.

Stricter invocation mode (`-Dognl.UseStricterInvocation`, on by default) refuses direct calls to a short, fixed
list of JDK members such as `Runtime`, `ProcessBuilder` and `System.exit`. It is a convenience guard against
accidents, not a security boundary. It keys on the declaring class of the method OGNL invokes, so it cannot see
a method the JDK invokes on the expression's behalf (reflection proxies, `java.beans`, and similar), and the
list will not be extended to chase such paths.

What counts as a vulnerability in OGNL:

- A member that a restrictive `MemberAccess` denies is nevertheless reachable from an expression, in
  interpreted or compiled mode. Please report it.
- A construct that the installed `NodeGuard` refuses is evaluated anyway, in interpreted mode or through
  `Ognl.compileExpression`. Please report it.
- OGNL crashes or loops while parsing attacker-controlled input in a way `expressionMaxLength` does not
  prevent. Please report it.

What does not:

- Circumventing the stricter-invocation list while a permissive `MemberAccess` (including the default one)
  is in place. That configuration already grants an expression everything public, and the list is not the layer
  that is supposed to stop it.
- Time or memory consumed by evaluating a construct the application allows, for example a large array, a long
  shift or a deeply nested projection. Restricting the language is the application's decision, made with a
  `NodeGuard`.
- Getting around a `NodeGuard` while the `MemberAccess` lets the expression call methods on objects of the
  `ognl` package.

## Reporting a Vulnerability

Do not report security vulnerabilities using Github Issues, please contact [security@orphan.software](mailto:security@orphan.software) or contact [Tidelift Security](https://tidelift.com/security) directly before taking any action .
