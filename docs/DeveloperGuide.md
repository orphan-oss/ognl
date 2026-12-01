---
author:
- Drew Davidson
- Łukasz Lenart
title: OGNL Developer Guide
---

# Introduction

OGNL as a language allows for the navigation of Java objects through a
concise syntax that allows for specifying, where possible, symmetrically
settable and gettable values. The language specifies a syntax that
attempts to provide as high a level of abstraction as possible for
navigating object graphs; this usually means specifying paths through
and to JavaBeans properties, collection indices, etc. rather than
directly accessing property getters and setters (collectively know as
*accessors*).

The normal usage of OGNL is to embed the language inside of other
constructs to provide a place for flexible binding of values from one
place to another. An example of this is a web application where values
need to be bound from a model of some sort to data transfer objects that
are operated on by a view. Another example is an XML configuration file
wherein values are generated via expressions which are then bound to
configured objects.

## Embedding OGNL

The `ognl.Ognl` class contains convenience methods for evaluating OGNL
expressions. You can do this in two stages, parsing an expression into
an internal form and then using that internal form to either set or get
the value of a property; or you can do it in a single stage, and get or
set a property using the String form of the expression directly. It is
more efficient to pre-compile the expression to it's parsed form,
however, and this is the recommended usage.

OGNL expressions can be evaluated without any external context, or they
can be provided with an execution environment that sets up custom
extensions to modify the way that expressions are evaluated.

The following example illustrates how to encapsulate the parsing of an
OGNL expression within an object so that execution will be more
efficient. The class then takes an `OgnlContext` and a root object to
evaluate against.

```java
import ognl.Ognl;
import ognl.OgnlContext;

public class OgnlExpression {

    private Object expression;

    public OgnlExpression(String expressionString) throws OgnlException {
        expression = Ognl.parseExpression(expressionString);
    }

    public Object getExpression() {
        return expression;
    }

    public Object getValue(OgnlContext context, Object rootObject) throws OgnlException {
        return Ognl.getValue(getExpression(), context, rootObject);
    }

    public void setValue(OgnlContext context, Object rootObject, Object value) throws OgnlException {
        Ognl.setValue(getExpression(), context, rootObject, value);
    }
}
```

## Extending OGNL

OGNL expressions are not evaluated in a static environment, as Java
programs are. Expressions are not compiled to bytecode at the expression
level based on static class reachability. The same expression can have
multiple paths through an object graph depending upon the root object
specified and the dynamic results of the navigation. Objects that are
delegated to handle all of the access to properties of objects, elements
of collections, methods of objects, resolution of class names to classes
and converting between types are collectively known as *OGNL
extensions*. The following chapters delve more deeply into these
extensions and provide a roadmap as to how they are used within OGNL to
customize the dynamic runtime environment to suit the needs of the
embedding program.

### Property Accessors

When navigating an OGNL expression many of the elements that are found
are properties. Properties can be many things depending on the object
being accessed. Most of the time these property names resolve to
JavaBeans properties that conform to the set/get pattern. Other objects
(such as `Map`) access properties as keyed values. Regardless of access
methodology the OGNL syntax remains the same. Under the hood, however,
there are `PropertyAccessor` objects that handle the conversion of
property name to an actual access to an objects' properties.

```java
public interface PropertyAccessor 
{    
    Object getProperty( Map context, Object target, Object name ) throws OgnlException;
    void setProperty( Map context, Object target, Object name, Object value ) throws OgnlException;
}
```

You can set a property accessor on a class-by-class basis using
OgnlRuntime.setPropertyAccessor(). There are default property accessors
for `Object` (which uses JavaBeans patterns to extract properties) and
`Map` (which uses the property name as a key).

### Method Accessors

Method calls are another area where OGNL needs to do lookups for methods
based on dynamic information. The MethodAccessor interface provides a
hook into how OGNL calls a method. When a static or instance method is
requested the implementor of this interface is called to actually
execute the method.

```java
public interface MethodAccessor
{
    Object callStaticMethod( Map context, Class targetClass, String methodName, List args ) throws MethodFailedException;
    Object callMethod( Map context, Object target, String methodName, List args ) throws MethodFailedException;
}
```

You can set a method accessor on a class-by-class basis using
OgnlRuntime.setMethodAccessor(). The is a default method accessor for
`Object` (which simply finds an appropriate method based on method name
and argument types and uses reflection to call the method).

### Elements Accessors

Since iteration is a built-in function of OGNL and many objects support
the idea of iterating over the contents of an object (i.e. the object.{
... } syntax) OGNL provides a hook into how iteration is done. The
`ElementsAccessor` interface defines how iteration is done based on a
source object. Simple examples could be a `Collection` elements
accessor, which would simply

```java
public interface ElementsAccessor
{
    Enumeration getElements( Object target ) throws OgnlException;
}
```

You can set a method accessor on a class-by-class basis using
OgnlRuntime.setElementsAccessor(). There are default elements accessors
for `Object` (which returns an `Enumeration` of itself as the only
object), `Map` (which iterates over the values in the `Map`), and
Collection (which uses the collection's iterator()). One clever use of
`ElementsAccessor`s is the `NumberElementsAccessor` class which allows
for generating numeric sequences from 0 to the target value. For example
the expression `(100).{ #this }` will generate a list of 100 integers
ranged 0..99.

### Class References

In the sections on accessing static field and static methods it stated
that classes must be full-specified in between the class reference
specifier (`@``<classname>``@`&lt;field|method&gt;`@`). This is not
entirely true; the default `ClassResolver` simply looks up the name of
the class and assumes that it is fully specified. The `ClassResolver`
interface is included in the OGNL context to perform lookup of classes
when an expression is evaluated. This makes it possible to specify, for
example, a list of imports that are specific to a particular
`setValue()` or `getValue()` context in order to look up classes. It
also makes class references agreeably short because you don't have to
full specify a class name.

```java
public interface ClassResolver
{
    Class classForName(Map context, String className) throws ClassNotFoundException;
}
```

You can set a class resolver on a context basis using the `Ognl` methods
addDefaultContext() and createDefaultContext().

### Type Conversion

When performing set operations on properties or calling methods it is
often the case that the values you want to set have a different type
from the expected type of the class. OGNL supports a context variable
(set by
`OgnlRuntime.setTypeConverter(Map context, TypeConverter typeConverter)`)
that will allow types to be converted from one to another. The default
type converter that is uses is the `ognl.DefaultTypeConverter`, which
will convert among numeric types `(Integer`, `Long`, `Short`, `Double`,
`Float`, `BigInteger`, `BigDecimal`, and their primitive equivalents),
string types (`String`, `Character`) and `Boolean`. Should you need
specialized type conversion (one popular example is in Servlets where
you have a `String[]` from an `HttpServletRequest.getParameters()` and
you want to set values with it in other objects; a custom type converter
can be written (most likely subclassing `ognl.DefaultTypeConverter`) to
convert `String[]` to whatever is necessary.

```java
public interface TypeConverter
{
    Object convertValue(Map context, Object target, Member member, String propertyName, Object value, Class toType);
}
```

Note that `ognl.DefaultTypeConverter` is much easier to subclass; it
implements `TypeConverter` and calls it's own
`convertValue(Map context, Object value, Class toType)` method and
already provides the numeric conversions. For example, the above
converter (i.e. converting `String[]` to `int[]` for a list of
identifier parameters in a request) implemented as a subclass of
`ognl.DefaultTypeConverter`:

```java
HttpServletRequest request;
Map context = Ognl.createDefaultContext(this);

/* Create an anonymous inner class to handle special conversion */
Ognl.setTypeConverter(context, new ognl.DefaultTypeConverter() {
    public Object convertValue(Map context, Object value, Class toType)
    {
        Object  result = null;

        if ((toType == int[].class) && (value instanceof String[].class)) {
            String  sa = (String[])value;
            int[]   ia = new int[sa.length];

            for (int i = 0; i < sa.length; i++) {
                Integer     cv;

                cv = (Integer)super.convertValue(context,
                                                    sa[i],
                                                    Integer.class);
                ia[i] = cv.intValue();
            }
            result = ia;
        } else {
            result = super.convertValue(context, value, toType);
        }
        return result;
    }
});
/* Setting values within this OGNL context will use the above-defined TypeConverter */
Ognl.setValue("identifiers",
                context,
                this,
                request.getParameterValues("identifier"));
```

### Member Access

Normally in Java the only members of a class (fields, methods) that can
be accessed are the ones defined with public access. OGNL includes an
interface that you can set globally (using
`OgnlContext.setMemberAccessManager()`) that allows you to modify the
runtime in Java 2 to allow access to private, protected and package
protected fields and methods. Included in the OGNL package is the
`DefaultMemberAccess` class. It contains a constructor that allows you
to selectively lower the protection on any private, protected or package
protected members` using the AccessibleObject` interface in Java2. The
default class can be subclasses to select different objects for which
accessibility is allowed.

```java
public interface MemberAccess
{
    public Object setup( Member member );
    public void restore( Member member, Object state );
    public boolean isAccessible( Member member );
}
```

### Null Handler

When navigating a chain sometimes properties or methods will evaluate to
null, causing subsequent properties or method calls to fail with
`NullPointerException`s. Most of the time this behaviour is correct (as
it is with Java), but sometimes you want to be able to dynamically
substitute another object in place of `null`. The `NullHandler`
interface allows you to specify on a class-by-class basis how nulls are
handled within OGNL expressions. Implementing this interface allows you
to intercept when methods return `null` and properties evaluate to
`null` and allow you to substitute a new value. Since you are given the
source of the method or property a really clever implementor might write
the property back to the object so that subsequent invocations do not
return or evaluate to `null`.

```java
public interface NullHandler
{
    public Object nullMethodResult(Map context, Object target, String methodName, List args);
    public Object nullPropertyValue(Map context, Object target, Object property);
}
```

`NullHandler` implementors are registered with OGNL using the
`OgnlRuntime.setNullHandler()` method.

## Generic Context

As of OGNL 3.5.0, the `OgnlContext` class and related interfaces support a self-referential generic type parameter. This feature enables type-safe custom context implementations while maintaining proper type information throughout the evaluation chain.

### Overview

The generic context feature introduces a type parameter `C extends OgnlContext<C>` to:
- `OgnlContext<C>` - The main context class
- `MemberAccess<C>` - Controls member accessibility
- `ClassResolver<C>` - Resolves class names to classes
- `TypeConverter<C>` - Converts between types
- `Node<C>` - AST node interface
- All related interfaces and implementations

This allows developers to create custom context implementations that extend `OgnlContext` while preserving type safety throughout the OGNL evaluation process.

### Basic Usage

For most use cases, you don't need to specify the generic type explicitly. OGNL provides convenience methods that work with the default `OgnlContext`:

```java
// Create a default context
OgnlContext context = Ognl.createDefaultContext(rootObject);

// Evaluate an expression
Object value = Ognl.getValue("property.name", context, rootObject);
```

### Creating Custom Context Implementations

To create a type-safe custom context that extends `OgnlContext`:

```java
public class MyCustomContext extends OgnlContext<MyCustomContext> {

    private String customProperty;

    public MyCustomContext(MemberAccess<MyCustomContext> memberAccess) {
        super(memberAccess);
    }

    public String getCustomProperty() {
        return customProperty;
    }

    public void setCustomProperty(String value) {
        this.customProperty = value;
    }
}
```

### Custom Resolvers and Converters

The generic type parameter allows you to create custom implementations that have access to your custom context:

```java
public class MyClassResolver<C extends OgnlContext<C>> extends DefaultClassResolver<C> {
    @Override
    public <T> Class<T> classForName(String className, C context) throws ClassNotFoundException {
        // Access custom context properties if needed
        if (context instanceof MyCustomContext) {
            MyCustomContext myContext = (MyCustomContext) context;
            // Use custom context properties
        }
        return super.classForName(className, context);
    }
}

public class MyTypeConverter<C extends OgnlContext<C>> extends DefaultTypeConverter<C> {
    @Override
    public Object convertValue(C context, Object value, Class<?> toType) {
        // Custom type conversion logic with access to context
        if (toType == MyCustomType.class && context instanceof MyCustomContext) {
            // Use custom context for conversion
        }
        return super.convertValue(context, value, toType);
    }
}
```

### Using Custom Context with OGNL

To use your custom context implementation:

```java
// Create custom implementations
MyCustomContext context = new MyCustomContext(new DefaultMemberAccess());
context.setCustomProperty("custom value");

// Optionally set custom resolver and converter
MyClassResolver<MyCustomContext> classResolver = new MyClassResolver<>();
MyTypeConverter<MyCustomContext> typeConverter = new MyTypeConverter<>();

// Create context with custom components
MyCustomContext context = new MyCustomContext(
    new DefaultMemberAccess(),
    classResolver,
    typeConverter
);

// Set the root object
context.withRoot(rootObject);

// Evaluate expressions
Object value = Ognl.getValue(expression, context, rootObject);
```

### Using the Builder Pattern

`OgnlContext` provides a builder pattern for creating contexts with custom implementations:

```java
// Create a builder with a provider function
OgnlContext.Builder<MyCustomContext> builder = new OgnlContext.Builder<>(
    b -> new MyCustomContext(
        b.getMemberAccess(),
        b.getClassResolver(),
        b.getTypeConverter(),
        b.getInitialContext()
    )
);

// Configure the builder
MyCustomContext context = builder
    .withMemberAccess(new DefaultMemberAccess())
    .withClassResolver(new MyClassResolver<>())
    .withTypeConverter(new MyTypeConverter<>())
    .withRoot(rootObject)
    .withInitialContext(initialValues)
    .build();
```

### Type Safety Benefits

The generic context provides several type safety benefits:

1. **Compile-time Type Checking**: Custom resolver and converter methods receive the correct context type
2. **IDE Support**: Better code completion and refactoring support
3. **Type Preservation**: The context type is preserved through the evaluation chain
4. **No Casting Required**: When using custom contexts, type casts are minimized

### Backward Compatibility

The generic context feature is fully backward compatible. Existing code continues to work without modification:

```java
// All existing code continues to work
OgnlContext context = Ognl.createDefaultContext(root);
Object value = Ognl.getValue(expression, context, root);
```

When you don't specify a generic type, `OgnlContext<OgnlContext>` is used as the default, which maintains all existing behavior.

### Example: Custom Security Context

Here's a complete example implementing a custom context with enhanced security features:

```java
public class SecurityContext extends OgnlContext<SecurityContext> {

    private final Set<String> allowedPackages;

    public SecurityContext(MemberAccess<SecurityContext> memberAccess,
                          Set<String> allowedPackages) {
        super(memberAccess);
        this.allowedPackages = allowedPackages;
    }

    public boolean isPackageAllowed(String packageName) {
        return allowedPackages.contains(packageName);
    }
}

public class SecurityClassResolver extends DefaultClassResolver<SecurityContext> {
    @Override
    public <T> Class<T> classForName(String className, SecurityContext context)
            throws ClassNotFoundException {
        // Extract package name
        String packageName = className.substring(0, className.lastIndexOf('.'));

        // Check if package is allowed
        if (!context.isPackageAllowed(packageName)) {
            throw new ClassNotFoundException(
                "Access to package " + packageName + " is not allowed");
        }

        return super.classForName(className, context);
    }
}

// Usage
Set<String> allowedPackages = Set.of("com.myapp", "java.util");
SecurityContext context = new SecurityContext(
    new DefaultMemberAccess(),
    allowedPackages
);
context.setClassResolver(new SecurityClassResolver());
context.withRoot(rootObject);

// Only classes from allowed packages can be accessed
Object value = Ognl.getValue("@com.myapp.MyClass@getValue()", context, rootObject);
```

## Other API features

### Tracing Evaluations

As of OGNL 2.5.0 the `OgnlContext` object can automatically tracks
evaluations of expressions. This tracking is kept in the `OgnlContext`
as currentEvaluation during the evaluation. After execution you can
access the last evaluation through the lastEvaluation property of
`OgnlContext`.

> **Note**
>
> The tracing feature is turned off by default. If you wish to turn it
> on there is a `setTraceEvaluations()` method on `OgnlContext` that you
> can call.

Any [method accessor](#method-accessors), [elements
accessor](#elements-accessors), [type converter](#type-conversion),
[property accessor](#property-accessors) or [null handler](#null-handler)
may find this useful to give context to the operation being performed.
The `Evaluation` object is itself a tree and can be traversed up, down
and left and right through siblings to determine the exact circumstances
of an evaluation. In addition the `Evaluation` object tracks the node
that was performing the operation, the source object on which that
operation was being performed and the result of the operation. If an
exception is thrown during execution the user can get the last
evaluation's last descendant to find out exactly which subexpression
caused the error. The exception is also tracked in the `Evaluation`.

### Node Visitor

`Ognl.parseExpression()` returns a tree of `Node` objects, one node class per language
construct (`ASTProperty`, `ASTMethod`, `ASTList`, ...). A `NodeVisitor` lets you write code
against those types without `instanceof` chains or comparing class names.

`NodeVisitor<C, R, P>` has one `visit` method for every node class, plus `visitNode`. `C` is the
context type, `R` the type of the result and `P` the type of an argument that is passed through
unchanged. Only `visitNode` is abstract:

- every `visit` method is a default method that calls `visitNode`, so you override the ones for
  the node types you care about and handle everything else in one place;
- `ASTRootVarRef` (`#root`) and `ASTThisVarRef` (`#this`) extend `ASTVarRef`, and their `visit`
  methods call `visit(ASTVarRef, ...)` by default. A rule written for variable references covers
  them too, unless you override the more specific methods;
- when a node class is added to OGNL it gets its own default method, and existing visitors keep
  compiling. They receive the new node in `visitNode`, or in the `visit` method of its superclass
  when the new class extends a node class that has one.

`Node.accept(visitor, data)` calls the method that matches the node. It does not visit the
children: a visitor that wants to walk the tree calls `accept` on them itself.

The following visitor answers whether an expression calls any method:

```java
class CallsMethods<C extends OgnlContext<C>> implements NodeVisitor<C, Boolean, Void> {

    @Override
    public Boolean visitNode(Node<C> node, Void data) throws OgnlException {
        for (int i = 0; i < node.jjtGetNumChildren(); i++) {
            if (node.jjtGetChild(i).accept(this, data)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public Boolean visit(ASTMethod<C> node, Void data) {
        return true;
    }

    @Override
    public Boolean visit(ASTStaticMethod<C> node, Void data) {
        return true;
    }
}

Node<C> tree = (Node<C>) Ognl.parseExpression("user.name.toUpperCase()");
boolean callsMethods = tree.accept(new CallsMethods<>(), null);   // true
```

### Node Guard

A `NodeGuard` decides which language constructs an expression may contain. It has one method,
`boolean isAllowed(Node<C> node)`, and is installed on the `OgnlContext` next to the
`MemberAccess`:

```java
NodeGuard<C> guard = NodeTypeGuard.denying(ASTCtor.class, ASTShiftLeft.class);
C context = Ognl.createDefaultContext(root, memberAccess, classResolver, converter, guard);

Ognl.getValue("name", context, root);                          // "Ann"
Ognl.getValue("false ? new int[10] : name", context, root);    // NodeNotAllowedException
```

With the builder, use `withNodeGuard(guard)`. No guard is installed by default.

Before OGNL evaluates or compiles a parsed expression in such a context, it asks the guard about
**every node of the tree** and throws a `NodeNotAllowedException` when one of them is refused.
The expression is accepted or refused as a whole: in the example above the constructor would
never run, and the expression is refused all the same, before any part of it is evaluated. The
exception names the class of the refused node (`getNodeClass()`), not the expression.

The same rule applies wherever a tree gets evaluated: the `Ognl.getValue()` and `setValue()`
methods, `Node.getValue()` and `setValue()` called directly, a string or a node evaluated by the
expression itself (`(#expr)(#root)`), lambdas, the bodies of projections and selections,
`Ognl.compileExpression()`, and `Ognl.isConstant()`, `isSimpleProperty()` and
`isSimpleNavigationChain()`. A string that an expression evaluates at run time is parsed into a
tree of its own: it is checked as a whole when the expression reaches it, by which time the
parts of the outer expression before it have run. A tree that was approved by a guard is not
checked by that guard again, so caching parsed expressions keeps working as before.

#### Allow-lists and deny-lists

`NodeTypeGuard` is configured with node classes.

- `NodeTypeGuard.denying(...)` refuses the listed node classes and allows all others.
- `NodeTypeGuard.allowing(...)` allows the listed node classes and refuses all others, including
  node classes added to OGNL in a later version. This is the safer choice for expressions that
  come from outside the application.

Both match the exact class of a node: listing `ASTVarRef` does not cover `#root`
(`ASTRootVarRef`) or `#this` (`ASTThisVarRef`).

An allow-list for plain property navigation, such as `address.city`, needs three node classes:

```java
NodeGuard<C> navigationOnly = NodeTypeGuard.allowing(ASTProperty.class, ASTChain.class, ASTConst.class);
C context = Ognl.createDefaultContext(root, memberAccess, null, null, navigationOnly);

Ognl.getValue("address.city", context, root);             // "Krakow"
Ognl.getValue("address.city.length()", context, root);    // NodeNotAllowedException: ognl.ASTMethod
```

#### Rules that look at a node

For a rule that needs more than the class of a node, extend `NodeVisitorGuard`. It is a
[node visitor](#node-visitor) that allows every node unless a `visit` method returns `false`.
OGNL asks about each node of the tree, so a rule only looks at the node it is given, its children
and its parents:

```java
class NoNestedLists<C extends OgnlContext<C>> extends NodeVisitorGuard<C> {

    @Override
    public Boolean visit(ASTList<C> node, Void data) {
        for (int i = 0; i < node.jjtGetNumChildren(); i++) {
            if (node.jjtGetChild(i) instanceof ASTList) {
                return false;
            }
        }
        return true;
    }
}

C context = Ognl.createDefaultContext(root, memberAccess, null, null, new NoNestedLists<>());

Ognl.getValue("{1, 2}", context, root);      // [1, 2]
Ognl.getValue("{1, {2}}", context, root);    // NodeNotAllowedException: ognl.ASTList
```

A `visit` method that returns `null` or throws an `OgnlException` refuses the node as well. You
can also implement `NodeGuard` directly.

#### Derived contexts

A context created from another `OgnlContext`, with `Ognl.addDefaultContext()` or with the
`OgnlContext` constructors that take an initial context, keeps the guard of that context. Passing
a different guard explicitly replaces it.

If you install your own `OgnlContext.Builder` with `Ognl.withBuilderProvider()`, it has to hand
`Builder.getNodeGuard()` to the context it creates. OGNL throws an `IllegalStateException` rather
than return a context that lost the guard it was asked for.

#### What a node guard does not do

- **It is not a resource limit.** A construct you allow can still allocate or loop as much as
  the expression asks for. Decide which constructs untrusted expressions need, and allow only
  those.
- **It depends on `MemberAccess`.** The nodes of a parsed expression are mutable objects, and a
  lambda hands its body to the expression as a value. Install a `MemberAccess` that denies the
  classes of the `ognl` package, as Apache Struts does; otherwise an expression can change a tree
  after the guard approved it.
- **It must be deterministic.** OGNL remembers that a guard instance approved a tree. The answer
  for a node must depend only on the node, its children and its parents, and must not change
  over time. For the same reason, a tree that your own code changes after it was approved
  (`jjtAddChild()`, `ASTConst.setValue()`) is not checked again.
- **Reuse the guard instance.** The approval is remembered per guard instance. A new instance for
  every evaluation makes OGNL check a cached tree every time.
- **It does not cover an `ExpressionAccessor` used directly.** `Ognl.getValue(ExpressionAccessor, ...)`
  and `setValue(ExpressionAccessor, ...)` run generated code and take no tree. Evaluate through
  the methods that take the tree, which check it even when it was compiled earlier.
- **It does not cover the source-generation methods of a node.** `toGetSourceString()` and
  `toSetSourceString()` are what the expression compiler calls after the tree was approved, and
  they evaluate parts of the expression. A custom `OgnlExpressionCompiler`, or any other code
  that calls them itself, calls `OgnlRuntime.requireAllowed(context, node)` first.
- **It is enforced by `SimpleNode`.** A `Node` implementation that does not extend it is asked
  about, but its own evaluation is outside OGNL's control.
