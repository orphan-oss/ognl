/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * and/or LICENSE file distributed with this work for additional
 * information regarding copyright ownership.  The ASF licenses
 * this file to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package ognl;

import ognl.enhance.ExpressionAccessor;
import ognl.enhance.OgnlExpressionCompiler;

import java.io.StringReader;
import java.lang.reflect.Member;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * This class provides static methods for parsing and interpreting OGNL expressions.
 * The simplest use of the Ognl class is to get the value of an expression from an object, without
 * extra context or pre-parsing.
 * <pre>
 * import ognl.Ognl; import ognl.OgnlException; try { result = Ognl.getValue(expression, root); }
 * catch (OgnlException ex) { // Report error or recover }
 * </pre>
 * <p>
 * This will parse the expression given and evaluate it against the root object given, returning the
 * result. If there is an error in the expression, such as the property is not found, the exception
 * is encapsulated into an {@link OgnlException OgnlException}.
 * <p>
 * Other more sophisticated uses of Ognl can pre-parse expressions. This provides two advantages: in
 * the case of user-supplied expressions it allows you to catch parse errors before evaluation and
 * it allows you to cache parsed expressions into an AST for better speed during repeated use. The
 * pre-parsed expression is always returned as an <code>Object</code> to simplify use for programs
 * that just wish to store the value for repeated use and do not care that it is an AST. If it does
 * care it can always safely cast the value to an <code>AST</code> type.
 * <p>
 * The Ognl class also takes a <i>context map</i> as one of the parameters to the set and get
 * methods. This allows you to put your own variables into the available namespace for OGNL
 * expressions. The default context contains only the <code>#root</code> and <code>#context</code>
 * keys, which are required to be present. The <code>addDefaultContext(Object, Map)</code> method
 * will alter an existing <code>Map</code> to put the defaults in. Here is an example that shows
 * how to extract the <code>documentName</code> property out of the root object and append a
 * string with the current user name in parens:
 * <pre>
 * private Map context = new HashMap(); public void setUserName(String value) {
 * context.put("userName", value); } try { // get value using our own custom context map result =
 * Ognl.getValue("documentName + \" (\" + ((#userName == null) ? \"&lt;nobody&gt;\" : #userName) +
 * \")\"", context, root); } catch (OgnlException ex) { // Report error or recover }
 * </pre>
 */
public abstract class Ognl {

    // Matched by message because JavaCharStream throws a plain Error for a failed buffer resize too.
    private static final String MALFORMED_UNICODE_ESCAPE = "Invalid escape character";

    private static volatile Integer expressionMaxLength = null;
    private static volatile Boolean expressionMaxLengthFrozen = Boolean.FALSE;

    /**
     * Applies a maximum allowed length on OGNL expressions for security reasons.
     *
     * @param expressionMaxLength the OGNL expressions maximum allowed length. Use null (default) to disable this functionality.
     * @throws SecurityException        if the caller is inside OGNL expression itself.
     * @throws IllegalStateException    if the expression maximum allowed length is frozen.
     * @throws IllegalArgumentException if the provided expressionMaxLength is &lt; 0.
     * @since 3.1.26
     */
    public static synchronized void applyExpressionMaxLength(Integer expressionMaxLength) {
        if (expressionMaxLengthFrozen) {
            throw new IllegalStateException("The OGNL expression maximum allowed length has been frozen and cannot be changed.");
        }
        if (expressionMaxLength != null && expressionMaxLength < 0) {
            throw new IllegalArgumentException("The provided OGNL expression maximum allowed length, " + expressionMaxLength + ", is illegal.");
        } else {
            Ognl.expressionMaxLength = expressionMaxLength;
        }
    }

    /**
     * Freezes (prevents updates to) the maximum allowed length on OGNL expressions at the current value.
     * This makes it clear to other OGNL callers that the value should not be changed.
     *
     * @throws SecurityException if the caller is inside OGNL expression itself.
     * @since 3.1.26
     */
    public static synchronized void freezeExpressionMaxLength() {
        Ognl.expressionMaxLengthFrozen = Boolean.TRUE;
    }

    /**
     * Thaws (allows updates to) the maximum allowed length on OGNL expressions.
     * This makes it clear to other OGNL callers that the value can (again) be changed.
     *
     * @throws SecurityException if the caller is inside OGNL expression itself.
     * @since 3.1.26
     */
    public static synchronized void thawExpressionMaxLength() {
        Ognl.expressionMaxLengthFrozen = Boolean.FALSE;
    }

    /**
     * Parses the given OGNL expression and returns a tree representation of the expression that can
     * be used by <CODE>Ognl</CODE> static methods.
     *
     * @param expression the OGNL expression to be parsed
     * @return a tree representation of the expression
     * @throws ExpressionSyntaxException if the expression is malformed, including a numeric
     *                                   literal that is out of range for its type
     * @throws OgnlException             if there is a pathological environmental problem
     */
    @SuppressWarnings("java:S1181")
    public static Object parseExpression(String expression) throws OgnlException {
        final Integer currentExpressionMaxLength = Ognl.expressionMaxLength;  // Limit access to the volatile variable to a single operation
        if (currentExpressionMaxLength != null && expression != null && expression.length() > currentExpressionMaxLength) {
            throw new OgnlException("Parsing blocked due to security reasons!",
                    new SecurityException("This expression exceeded maximum allowed length: " + expression));
        }
        try {
            assert expression != null;
            OgnlParser parser = new OgnlParser(new StringReader(expression));
            return parser.topLevelExpression();
        } catch (ParseException | TokenMgrError e) {
            throw new ExpressionSyntaxException(expression, e);
        } catch (Error e) {
            if (isMalformedUnicodeEscape(e)) {
                throw new ExpressionSyntaxException(expression, e);
            }
            throw e;
        }
    }

    private static boolean isMalformedUnicodeEscape(Error e) {
        return e.getMessage() != null && e.getMessage().startsWith(MALFORMED_UNICODE_ESCAPE);
    }

    /**
     * Parses and compiles the given expression using the {@link OgnlExpressionCompiler} returned
     * from {@link OgnlRuntime#getCompiler()}.
     *
     * @param context    The context to use.
     * @param root       The root object for the given expression.
     * @param expression The expression to compile.
     * @return The node with a compiled accessor set on {@link Node#getAccessor()} if compilation
     * was successfull. In instances where compilation wasn't possible because of a partially null
     * expression the {@link ExpressionAccessor} instance may be null and the compilation of this expression
     * still possible at some as yet indertermined point in the future.
     * @throws Exception If a compilation error occurs.
     */
    public static <C extends OgnlContext<C>> Node<C> compileExpression(C context, Object root, String expression) throws Exception {
        Node<C> expr = (Node<C>) Ognl.parseExpression(expression);

        OgnlRuntime.compileExpression(context, expr, root);

        return expr;
    }

    /**
     * Creates and returns a new standard naming context for evaluating an OGNL expression.
     *
     * @param root the root of the object graph
     * @return a new {@link OgnlContext} with the keys <CODE>root</CODE> and <CODE>context</CODE> set
     * appropriately
     */
    public static <C extends OgnlContext<C>> C createDefaultContext(Object root) {
        MemberAccess<C> memberAccess = new AbstractMemberAccess<>() {
            @Override
            public boolean isAccessible(C context, Object target, Member member, String propertyName) {
                int modifiers = member.getModifiers();
                return Modifier.isPublic(modifiers);
            }
        };
        return addDefaultContext(root, memberAccess, null, null, null);
    }

    /**
     * Creates and returns a new standard naming context for evaluating an OGNL expression.
     *
     * @param root the root of the object graph
     * @return a new {@link OgnlContext} with the keys <CODE>root</CODE> and <CODE>context</CODE> set
     * appropriately
     */
    public static <C extends OgnlContext<C>> C createDefaultContext(Object root, Map<String, Object> values) {
        C context = createDefaultContext(root);
        context.setValues(values);
        return context;
    }

    /**
     * Creates and returns a new standard naming context for evaluating an OGNL expression.
     *
     * @param root          The root of the object graph.
     * @param classResolver The resolver used to instantiate {@link Class} instances referenced in the expression.
     * @return a new OgnlContext with the keys <CODE>root</CODE> and <CODE>context</CODE> set
     * appropriately
     */
    public static <C extends OgnlContext<C>> C createDefaultContext(Object root, ClassResolver<C> classResolver) {
        MemberAccess<C> memberAccess = new AbstractMemberAccess<>() {
            @Override
            public boolean isAccessible(C context, Object target, Member member, String propertyName) {
                int modifiers = member.getModifiers();
                return Modifier.isPublic(modifiers);
            }
        };
        return addDefaultContext(root, memberAccess, classResolver, null, null);
    }

    /**
     * Creates and returns a new standard naming context for evaluating an OGNL expression.
     *
     * @param root          The root of the object graph.
     * @param classResolver The resolver used to instantiate {@link Class} instances referenced in the expression.
     * @param converter     Converter used to convert return types of an expression in to their desired types.
     * @return a new {@link OgnlContext} with the keys <CODE>root</CODE> and <CODE>context</CODE> set
     * appropriately
     */
    public static <C extends OgnlContext<C>> C createDefaultContext(Object root, ClassResolver<C> classResolver, TypeConverter<C> converter) {
        MemberAccess<C> memberAccess = new AbstractMemberAccess<>() {
            @Override
            public boolean isAccessible(C context, Object target, Member member, String propertyName) {
                int modifiers = member.getModifiers();
                return Modifier.isPublic(modifiers);
            }
        };
        return addDefaultContext(root, memberAccess, classResolver, converter, null);
    }

    /**
     * Creates and returns a new standard naming context for evaluating an OGNL expression.
     *
     * @param root          The root of the object graph.
     * @param memberAccess  Java security handling object to determine semantics for accessing normally private/protected
     *                      methods / fields.
     * @param classResolver The resolver used to instantiate {@link Class} instances referenced in the expression.
     * @param converter     Converter used to convert return types of an expression in to their desired types.
     * @return a new {@link OgnlContext} with the keys <CODE>root</CODE> and <CODE>context</CODE> set
     * appropriately
     */
    public static <C extends OgnlContext<C>> C createDefaultContext(Object root, MemberAccess<C> memberAccess, ClassResolver<C> classResolver, TypeConverter<C> converter) {
        return addDefaultContext(root, memberAccess, classResolver, converter, null);
    }

    /**
     * Creates and returns a new standard naming context for evaluating an OGNL expression.
     *
     * @param root             The root of the object graph.
     * @param memberAccess     Java security handling object to determine semantics for accessing normally private/protected
     *                         methods / fields.
     * @param classResolver    The resolver used to instantiate {@link Class} instances referenced in the expression.
     * @param converter        Converter used to convert return types of an expression in to their desired types.
     * @param nodeGuard        The guard that decides which nodes an expression evaluated in the new context may
     *                         contain, or null for none.
     * @param <C>              the type of the context
     * @return a new OgnlContext with the keys <CODE>root</CODE> and <CODE>context</CODE> set
     * appropriately
     */
    public static <C extends OgnlContext<C>> C createDefaultContext(Object root, MemberAccess<C> memberAccess, ClassResolver<C> classResolver, TypeConverter<C> converter, NodeGuard<C> nodeGuard) {
        return addDefaultContext(root, memberAccess, classResolver, converter, null, nodeGuard);
    }

    /**
     * Creates and returns a new standard naming context for evaluating an OGNL expression.
     *
     * @param root         The root of the object graph.
     * @param memberAccess Java security handling object to determine semantics for accessing normally private/protected
     *                     methods / fields.
     * @return a new {@link OgnlContext} with the keys <CODE>root</CODE> and <CODE>context</CODE> set
     * appropriately
     */
    public static <C extends OgnlContext<C>> C createDefaultContext(Object root, MemberAccess<C> memberAccess) {
        return addDefaultContext(root, memberAccess, null, null, null);
    }

    /**
     * Appends the standard naming context for evaluating an OGNL expression into the context given
     * so that cached maps can be used as a context.
     *
     * @param root    the root of the object graph
     * @param context the context to which OGNL context will be added.
     * @return {@link OgnlContext} with the keys <CODE>root</CODE> and <CODE>context</CODE> set
     * appropriately
     * @deprecated use ono of {{addDefaultContext()}} which accepts {@link MemberAccess}
     */
    @Deprecated(forRemoval = true)
    public static <C extends OgnlContext<C>> C addDefaultContext(Object root, C context) {
        if (context == null) {
            return addDefaultContext(root, Ognl.<C>publicMemberAccess(), null, null, null);
        }
        return addDefaultContext(root, context.getMemberAccess(), context.getClassResolver(), context.getTypeConverter(), context);
    }

    /**
     * Appends the standard naming context for evaluating an OGNL expression into the context given
     * so that cached maps can be used as a context.
     *
     * @param root          The root of the object graph.
     * @param classResolver The resolver used to instantiate {@link Class} instances referenced in the expression.
     * @param context       The context to which OGNL context will be added.
     * @return Context Map with the keys <CODE>root</CODE> and <CODE>context</CODE> set
     * appropriately
     * @deprecated use ono of {{addDefaultContext()}} which accepts {@link MemberAccess}
     */
    @Deprecated(forRemoval = true)
    public static <C extends OgnlContext<C>> C addDefaultContext(Object root, ClassResolver<C> classResolver, C context) {
        if (context == null) {
            return addDefaultContext(root, publicMemberAccess(), classResolver, null, null);
        }
        return addDefaultContext(root, context.getMemberAccess(), classResolver, context.getTypeConverter(), context);
    }

    /**
     * Appends the standard naming context for evaluating an OGNL expression into the context given
     * so that cached maps can be used as a context.
     *
     * @param root          The root of the object graph.
     * @param classResolver The resolver used to instantiate {@link Class} instances referenced in the expression.
     * @param converter     Converter used to convert return types of an expression in to their desired types.
     * @param context       The context to which OGNL context will be added.
     * @return Context Map with the keys <CODE>root</CODE> and <CODE>context</CODE> set
     * appropriately
     * @deprecated use ono of {{addDefaultContext()}} which accepts {@link MemberAccess}
     */
    @Deprecated(forRemoval = true)
    public static <C extends OgnlContext<C>> C addDefaultContext(Object root, ClassResolver<C> classResolver, TypeConverter<C> converter, C context) {
        MemberAccess<C> memberAccess = context == null ? publicMemberAccess() : context.getMemberAccess();
        return addDefaultContext(root, memberAccess, classResolver, converter, context);
    }

    private static <C extends OgnlContext<C>> MemberAccess<C> publicMemberAccess() {
        return new AbstractMemberAccess<>() {
            @Override
            public boolean isAccessible(C context, Object target, Member member, String propertyName) {
                return Modifier.isPublic(member.getModifiers());
            }
        };
    }

    public static <C extends OgnlContext<C>> C addDefaultContext(Object root, MemberAccess<C> memberAccess, ClassResolver<C> classResolver, TypeConverter<C> converter) {
        return addDefaultContext(root, memberAccess, classResolver, converter, null);
    }

    /**
     * Appends the standard naming context for evaluating an OGNL expression into the context given
     * so that cached maps can be used as a context.
     *
     * @param root           the root of the object graph
     * @param memberAccess   Definition for handling private/protected access.
     * @param classResolver  The class loading resolver that should be used to resolve class references.
     * @param converter      The type converter to be used by default.
     * @param initialContext Default context to use, if not an {@link OgnlContext} will be dumped into
     *                       a new {@link OgnlContext} object.
     * @return Context Map with the keys <CODE>root</CODE> and <CODE>context</CODE> set
     * appropriately
     */
    public static <C extends OgnlContext<C>> C addDefaultContext(Object root, MemberAccess<C> memberAccess, ClassResolver<C> classResolver, TypeConverter<C> converter, Map<String, Object> initialContext) {
        return addDefaultContext(root, memberAccess, classResolver, converter, initialContext, null);
    }

    /**
     * Appends the standard naming context for evaluating an OGNL expression into the context given so that
     * cached maps can be used as a context.
     *
     * @param root             the root of the object graph
     * @param memberAccess     Definition for handling private/protected access.
     * @param classResolver    The class loading resolver that should be used to resolve class references.
     * @param converter        The type converter to be used by default.
     * @param initialContext   Default context to use, if not an {@link OgnlContext} will be dumped into
     *                         a new {@link OgnlContext} object.
     * @param nodeGuard        The guard that decides which nodes an expression evaluated in the context may
     *                         contain. When null, the guard of {@code initialContext} is kept if it is an
     *                         {@link OgnlContext} that has one.
     * @return Context Map with the keys <CODE>root</CODE> and <CODE>context</CODE> set appropriately
     */
    public static <C extends OgnlContext<C>> C addDefaultContext(Object root, MemberAccess<C> memberAccess, ClassResolver<C> classResolver, TypeConverter<C> converter, Map<String, Object> initialContext, NodeGuard<C> nodeGuard) {
        C context = getBuilderProvider(memberAccess)
                .withMemberAccess(memberAccess)
                .withClassResolver(classResolver)
                .withTypeConverter(converter)
                .withInitialContext(initialContext)
                .withNodeGuard(nodeGuard)
                .withRoot(root)
                .build();

        NodeGuard<?> expected = nodeGuard;
        if (expected == null && initialContext instanceof OgnlContext) {
            expected = ((OgnlContext<?>) initialContext).getNodeGuard();
        }
        if (expected != null && context.getNodeGuard() != expected) {
            throw new IllegalStateException("The OgnlContext.Builder installed with Ognl.withBuilderProvider() "
                    + "returned a context without the requested NodeGuard; it must pass Builder.getNodeGuard() "
                    + "to the context it creates");
        }
        return context;
    }

    private static final AtomicReference<OgnlContext.Builder<?>> builderProvider = new AtomicReference<>();

    public static <C extends OgnlContext<C>> OgnlContext.Builder<C> getBuilderProvider(MemberAccess<C> memberAccess) {
        @SuppressWarnings("unchecked")
        OgnlContext.Builder<C> builder = (OgnlContext.Builder<C>) Ognl.builderProvider.get();

        return Objects.requireNonNullElseGet(builder, () ->
                new OgnlContext.Builder<>(b -> {
                    OgnlContext<C> context = new OgnlContext<>(memberAccess, b.getClassResolver(), b.getTypeConverter(), b.getInitialContext(), b.getNodeGuard());

                    // Preserve the original root context when it exists and has user-defined variables,
                    // but allow setting a new root in normal cases (e.g., initial context creation)
                    Map<String, Object> initialContext = b.getInitialContext();
                    Object newRoot = b.getRoot();

                    // Check if initialContext is an OgnlContext to apply root preservation logic from PR #449
                    if (initialContext instanceof OgnlContext) {
                        @SuppressWarnings("unchecked")
                        OgnlContext<C> ognlInitialContext = (OgnlContext<C>) initialContext;

                        if (ognlInitialContext.getRoot() != null &&
                                ognlInitialContext.size() > 0 && newRoot != ognlInitialContext.getRoot()) {
                            // Only preserve the original root if the context has user variables and
                            // the new root is different (indicating nested evaluation like list processing)
                            return context.withRoot(ognlInitialContext.getRoot());
                        }
                    }

                    // Default behavior: set the new root
                    return context.withRoot(newRoot);
                }));
    }

    public static <C extends OgnlContext<C>> void withBuilderProvider(OgnlContext.Builder<C> provider) {
        Ognl.builderProvider.set(provider);
    }

    /**
     * Gets the currently configured {@link TypeConverter} for the given context - if any.
     *
     * @param context The context to get the converter from.
     * @return The converter - or null if none found.
     */
    public static <C extends OgnlContext<C>> TypeConverter<C> getTypeConverter(C context) {
        if (context != null) {
            return context.getTypeConverter();
        }
        return null;
    }

    /**
     * Sets the root object to use for all expressions in the given context - doesn't necessarily replace
     * root object instances explicitly passed in to other expression resolving methods on this class.
     *
     * @param context The context to store the root object in.
     * @param root    The root object.
     */
    public static <C extends OgnlContext<C>> void setRoot(C context, Object root) {
        context.withRoot(root);
    }

    /**
     * Gets the stored root object for the given context - if any.
     *
     * @param context The context to get the root object from.
     * @return The root object - or null if none found.
     */
    public static <C extends OgnlContext<C>> Object getRoot(C context) {
        return context.getRoot();
    }

    /**
     * Gets the last {@link Evaluation} executed on the given context.
     *
     * @param context The context to get the evaluation from.
     * @return The {@link Evaluation} - or null if none was found.
     */
    public static <C extends OgnlContext<C>> Evaluation<C> getLastEvaluation(C context) {
        return context.getLastEvaluation();
    }

    /**
     * Evaluates the given OGNL expression tree to extract a value from the given root object. The
     * default context is set for the given context and root via <CODE>addDefaultContext()</CODE>.
     *
     * @param tree    the OGNL expression tree to evaluate, as returned by parseExpression()
     * @param context the naming context for the evaluation
     * @param root    the root object for the OGNL expression
     * @return the result of evaluating the expression
     * @throws MethodFailedException            if the expression called a method which failed
     * @throws NoSuchPropertyException          if the expression referred to a nonexistent property
     * @throws InappropriateExpressionException if the expression can't be used in this context
     * @throws OgnlException                    if there is a pathological environmental problem
     */
    public static <C extends OgnlContext<C>> Object getValue(Object tree, C context, Object root) throws OgnlException {
        return getValue(tree, context, root, null);
    }

    /**
     * Evaluates the given OGNL expression tree to extract a value from the given root object. The
     * default context is set for the given context and root via <CODE>addDefaultContext()</CODE>.
     *
     * @param tree       the OGNL expression tree to evaluate, as returned by parseExpression()
     * @param context    the naming context for the evaluation
     * @param root       the root object for the OGNL expression
     * @param resultType the converted type of the resultant object, using the context's type converter
     * @return the result of evaluating the expression
     * @throws MethodFailedException            if the expression called a method which failed
     * @throws NoSuchPropertyException          if the expression referred to a nonexistent property
     * @throws InappropriateExpressionException if the expression can't be used in this context
     * @throws OgnlException                    if there is a pathological environmental problem
     */
    public static <C extends OgnlContext<C>> Object getValue(Object tree, C context, Object root, Class<?> resultType) throws OgnlException {
        NodeApproval.require((Node<C>) tree, context);
        Object result;

        // Preserve original root context during nested evaluations (Issue #472)
        // Only update the context root if:
        // 1. Context has no root yet (initial evaluation), OR
        // 2. Root is the same as context root (not a nested call), OR
        // 3. Context is empty (no user variables)
        // This prevents nested evaluations (like lambda expressions in list operations)
        // from overwriting the original root, making #root references inaccessible
        boolean shouldUpdateRoot = context.getRoot() == null
                || context.getRoot() == root
                || context.size() == 0;

        C evaluationContext = shouldUpdateRoot ? context.withRoot(root) : context;

        Node<C> node = (Node) tree;

        if (node.getAccessor() != null) {
            result = node.getAccessor().get(evaluationContext, root);
        } else {
            result = node.getValue(evaluationContext, root);
        }

        if (resultType != null) {
            result = getTypeConverter(evaluationContext).convertValue(evaluationContext, root, null, null, result, resultType);
        }
        return result;
    }

    /**
     * Gets the value represented by the given pre-compiled expression on the specified root
     * object.
     *
     * @param expression The pre-compiled expression, as found in {@link Node#getAccessor()}.
     * @param context    The ognl context.
     * @param root       The object to retrieve the expression value from.
     * @return The value.
     */
    public static <C extends OgnlContext<C>> Object getValue(ExpressionAccessor<C> expression, C context, Object root) {
        return expression.get(context, root);
    }

    /**
     * Gets the value represented by the given pre-compiled expression on the specified root
     * object.
     *
     * @param expression The pre-compiled expression, as found in {@link Node#getAccessor()}.
     * @param context    The ognl context.
     * @param root       The object to retrieve the expression value from.
     * @param resultType The desired object type that the return value should be converted to using the {@link #getTypeConverter(OgnlContext)} }.
     * @return The value.
     */
    public static <C extends OgnlContext<C>> Object getValue(ExpressionAccessor<C> expression, C context, Object root, Class<?> resultType) {
        return getTypeConverter(context).convertValue(context, root, null, null, expression.get(context, root), resultType);
    }

    /**
     * Evaluates the given OGNL expression to extract a value from the given root object in a given
     * context
     *
     * @param expression the OGNL expression to be parsed
     * @param context    the naming context for the evaluation
     * @param root       the root object for the OGNL expression
     * @return the result of evaluating the expression
     * @throws MethodFailedException            if the expression called a method which failed
     * @throws NoSuchPropertyException          if the expression referred to a nonexistent property
     * @throws InappropriateExpressionException if the expression can't be used in this context
     * @throws OgnlException                    if there is a pathological environmental problem
     * @see #parseExpression(String)
     * @see #getValue(Object, Object)
     */
    public static <C extends OgnlContext<C>> Object getValue(String expression, C context, Object root) throws OgnlException {
        return getValue(expression, context, root, null);
    }

    /**
     * Evaluates the given OGNL expression to extract a value from the given root object in a given
     * context
     *
     * @param expression the OGNL expression to be parsed
     * @param context    the naming context for the evaluation
     * @param root       the root object for the OGNL expression
     * @param resultType the converted type of the resultant object, using the context's type converter
     * @return the result of evaluating the expression
     * @throws MethodFailedException            if the expression called a method which failed
     * @throws NoSuchPropertyException          if the expression referred to a nonexistent property
     * @throws InappropriateExpressionException if the expression can't be used in this context
     * @throws OgnlException                    if there is a pathological environmental problem
     * @see #parseExpression(String)
     * @see #getValue(Object, Object)
     */
    public static <C extends OgnlContext<C>> Object getValue(String expression, C context, Object root, Class<?> resultType) throws OgnlException {
        return getValue(parseExpression(expression), context, root, resultType);
    }

    /**
     * Evaluates the given OGNL expression tree to extract a value from the given root object.
     *
     * @param tree the OGNL expression tree to evaluate, as returned by parseExpression()
     * @param root the root object for the OGNL expression
     * @return the result of evaluating the expression
     * @throws MethodFailedException            if the expression called a method which failed
     * @throws NoSuchPropertyException          if the expression referred to a nonexistent property
     * @throws InappropriateExpressionException if the expression can't be used in this context
     * @throws OgnlException                    if there is a pathological environmental problem
     */
    public static Object getValue(Object tree, Object root)
            throws OgnlException {
        return getValue(tree, root, null);
    }

    /**
     * Evaluates the given OGNL expression tree to extract a value from the given root object.
     *
     * @param tree       the OGNL expression tree to evaluate, as returned by parseExpression()
     * @param root       the root object for the OGNL expression
     * @param resultType the converted type of the resultant object, using the context's type converter
     * @return the result of evaluating the expression
     * @throws MethodFailedException            if the expression called a method which failed
     * @throws NoSuchPropertyException          if the expression referred to a nonexistent property
     * @throws InappropriateExpressionException if the expression can't be used in this context
     * @throws OgnlException                    if there is a pathological environmental problem
     */
    @SuppressWarnings("unchecked")
    public static <C extends OgnlContext<C>> Object getValue(Object tree, Object root, Class<?> resultType) throws OgnlException {
        return getValue(tree, (C) createDefaultContext(root), root, resultType);
    }

    /**
     * Convenience method that combines calls to <code> parseExpression </code> and
     * <code> getValue</code>.
     *
     * @param expression the OGNL expression to be parsed
     * @param root       the root object for the OGNL expression
     * @return the result of evaluating the expression
     * @throws ExpressionSyntaxException        if the expression is malformed
     * @throws MethodFailedException            if the expression called a method which failed
     * @throws NoSuchPropertyException          if the expression referred to a nonexistent property
     * @throws InappropriateExpressionException if the expression can't be used in this context
     * @throws OgnlException                    if there is a pathological environmental problem
     * @see #parseExpression(String)
     * @see #getValue(Object, Object)
     */
    public static Object getValue(String expression, Object root) throws OgnlException {
        return getValue(expression, root, null);
    }

    /**
     * Convenience method that combines calls to <code> parseExpression </code> and
     * <code> getValue</code>.
     *
     * @param expression the OGNL expression to be parsed
     * @param root       the root object for the OGNL expression
     * @param resultType the converted type of the resultant object, using the context's type converter
     * @return the result of evaluating the expression
     * @throws ExpressionSyntaxException        if the expression is malformed
     * @throws MethodFailedException            if the expression called a method which failed
     * @throws NoSuchPropertyException          if the expression referred to a nonexistent property
     * @throws InappropriateExpressionException if the expression can't be used in this context
     * @throws OgnlException                    if there is a pathological environmental problem
     * @see #parseExpression(String)
     * @see #getValue(Object, Object)
     */
    public static Object getValue(String expression, Object root, Class<?> resultType) throws OgnlException {
        return getValue(parseExpression(expression), root, resultType);
    }

    /**
     * Evaluates the given OGNL expression tree to insert a value into the object graph rooted at
     * the given root object. The default context is set for the given context and root via <CODE>addDefaultContext()</CODE>.
     *
     * @param tree    the OGNL expression tree to evaluate, as returned by parseExpression()
     * @param context the naming context for the evaluation
     * @param root    the root object for the OGNL expression
     * @param value   the value to insert into the object graph
     * @throws MethodFailedException            if the expression called a method which failed
     * @throws NoSuchPropertyException          if the expression referred to a nonexistent property
     * @throws InappropriateExpressionException if the expression can't be used in this context
     * @throws OgnlException                    if there is a pathological environmental problem
     */
    @SuppressWarnings("unchecked")
    public static <C extends OgnlContext<C>> void setValue(Object tree, C context, Object root, Object value) throws OgnlException {
        NodeApproval.require((Node<C>) tree, context);
        Node<C> n = (Node<C>) tree;

        if (n.getAccessor() != null) {
            n.getAccessor().set(context, root, value);
            return;
        }

        n.setValue(context, root, value);
    }

    /**
     * Sets the value given using the pre-compiled expression on the specified root
     * object.
     *
     * @param expression The pre-compiled expression, as found in {@link Node#getAccessor()}.
     * @param context    The ognl context.
     * @param root       The object to set the expression value on.
     * @param value      The value to set.
     */
    public static <C extends OgnlContext<C>> void setValue(ExpressionAccessor<C> expression, C context, Object root, Object value) {
        expression.set(context, root, value);
    }

    /**
     * Evaluates the given OGNL expression to insert a value into the object graph rooted at the
     * given root object given the context.
     *
     * @param expression the OGNL expression to be parsed
     * @param root       the root object for the OGNL expression
     * @param context    the naming context for the evaluation
     * @param value      the value to insert into the object graph
     * @throws MethodFailedException            if the expression called a method which failed
     * @throws NoSuchPropertyException          if the expression referred to a nonexistent property
     * @throws InappropriateExpressionException if the expression can't be used in this context
     * @throws OgnlException                    if there is a pathological environmental problem
     */
    public static <C extends OgnlContext<C>> void setValue(String expression, C context, Object root, Object value) throws OgnlException {
        setValue(parseExpression(expression), context, root, value);
    }

    /**
     * Evaluates the given OGNL expression tree to insert a value into the object graph rooted at
     * the given root object.
     *
     * @param tree  the OGNL expression tree to evaluate, as returned by parseExpression()
     * @param root  the root object for the OGNL expression
     * @param value the value to insert into the object graph
     * @throws MethodFailedException            if the expression called a method which failed
     * @throws NoSuchPropertyException          if the expression referred to a nonexistent property
     * @throws InappropriateExpressionException if the expression can't be used in this context
     * @throws OgnlException                    if there is a pathological environmental problem
     */
    @SuppressWarnings("unchecked")
    public static <C extends OgnlContext<C>> void setValue(Object tree, Object root, Object value)
            throws OgnlException {
        setValue(tree, (C) createDefaultContext(root), root, value);
    }

    /**
     * Convenience method that combines calls to <code> parseExpression </code> and
     * <code> setValue</code>.
     *
     * @param expression the OGNL expression to be parsed
     * @param root       the root object for the OGNL expression
     * @param value      the value to insert into the object graph
     * @throws ExpressionSyntaxException        if the expression is malformed
     * @throws MethodFailedException            if the expression called a method which failed
     * @throws NoSuchPropertyException          if the expression referred to a nonexistent property
     * @throws InappropriateExpressionException if the expression can't be used in this context
     * @throws OgnlException                    if there is a pathological environmental problem
     * @see #parseExpression(String)
     * @see #setValue(Object, Object, Object)
     */
    public static void setValue(String expression, Object root, Object value)
            throws OgnlException {
        setValue(parseExpression(expression), root, value);
    }

    /**
     * Checks if the specified {@link Node} instance represents a constant
     * expression.
     *
     * @param tree    The {@link Node} to check.
     * @param context The context to use.
     * @return True if the node is a constant - false otherwise.
     * @throws OgnlException If an error occurs checking the expression.
     */
    public static <C extends OgnlContext<C>> boolean isConstant(Object tree, C context) throws OgnlException {
        NodeApproval.require((Node<C>) tree, context);
        return ((SimpleNode<C>) tree).isConstant(addDefaultContext(null, context));
    }

    /**
     * Checks if the specified expression represents a constant expression.
     *
     * @param expression The expression to check.
     * @param context    The context to use.
     * @return True if the node is a constant - false otherwise.
     * @throws OgnlException If an error occurs checking the expression.
     */
    public static <C extends OgnlContext<C>> boolean isConstant(String expression, C context) throws OgnlException {
        return isConstant(parseExpression(expression), context);
    }

    /**
     * Same as {@link #isConstant(String, OgnlContext)} - only the {@link Map} context
     * is created for you.
     *
     * @param tree The {@link Node} to check.
     * @return True if the node represents a constant expression - false otherwise.
     * @throws OgnlException If an exception occurs.
     */
    @SuppressWarnings("unchecked")
    public static <C extends OgnlContext<C>> boolean isConstant(Object tree) throws OgnlException {
        return isConstant(tree, (C) createDefaultContext(null));
    }

    /**
     * Same as {@link #isConstant(String, OgnlContext)} - only the {@link Map}
     * instance is created for you.
     *
     * @param expression The expression to check.
     * @return True if the expression represents a constant - false otherwise.
     * @throws OgnlException If an exception occurs.
     */
    @SuppressWarnings("unchecked")
    public static <C extends OgnlContext<C>> boolean isConstant(String expression) throws OgnlException {
        return isConstant(parseExpression(expression), (C) createDefaultContext(null));
    }

    public static <C extends OgnlContext<C>> boolean isSimpleProperty(Object tree, C context) throws OgnlException {
        NodeApproval.require((Node<C>) tree, context);
        return ((SimpleNode<C>) tree).isSimpleProperty(addDefaultContext(null, context));
    }

    public static <C extends OgnlContext<C>> boolean isSimpleProperty(String expression, C context) throws OgnlException {
        return isSimpleProperty(parseExpression(expression), context);
    }

    public static <C extends OgnlContext<C>> boolean isSimpleProperty(Object tree) throws OgnlException {
        return isSimpleProperty(tree, (C) createDefaultContext(null));
    }

    public static <C extends OgnlContext<C>> boolean isSimpleProperty(String expression) throws OgnlException {
        return isSimpleProperty(parseExpression(expression), (C) createDefaultContext(null));
    }

    public static <C extends OgnlContext<C>> boolean isSimpleNavigationChain(Object tree, C context) throws OgnlException {
        NodeApproval.require((Node<C>) tree, context);
        return ((SimpleNode<C>) tree).isSimpleNavigationChain(context);
    }

    public static <C extends OgnlContext<C>> boolean isSimpleNavigationChain(String expression, C context) throws OgnlException {
        return isSimpleNavigationChain(parseExpression(expression), context);
    }

    public static <C extends OgnlContext<C>> boolean isSimpleNavigationChain(Object tree) throws OgnlException {
        return isSimpleNavigationChain(tree, (C) createDefaultContext(null));
    }

    public static <C extends OgnlContext<C>> boolean isSimpleNavigationChain(String expression) throws OgnlException {
        return isSimpleNavigationChain(parseExpression(expression), (C) createDefaultContext(null));
    }

    /**
     * You can't make one of these.
     */
    private Ognl() {
    }
}
