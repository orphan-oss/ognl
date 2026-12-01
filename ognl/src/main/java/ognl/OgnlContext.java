/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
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

import ognl.enhance.LocalReference;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * This class defines the execution context for an OGNL expression
 */
public class OgnlContext<C extends OgnlContext<C>> implements Map<String, Object> {

    private static final String ROOT_CONTEXT_KEY = "root";
    private static final String THIS_CONTEXT_KEY = "this";
    private static final String TRACE_EVALUATIONS_CONTEXT_KEY = "_traceEvaluations";
    private static final String LAST_EVALUATION_CONTEXT_KEY = "_lastEvaluation";
    private static final String KEEP_LAST_EVALUATION_CONTEXT_KEY = "_keepLastEvaluation";
    private static final String IGNORE_READ_METHODS_CONTEXT_KEY = "_ignoreReadMethods";
    private static final String PROPERTY_KEY_PREFIX = "ognl";
    private static final boolean DEFAULT_IGNORE_READ_METHODS = false;
    public static final String CURRENT_CHAIN = "_currentChain";
    public static final String LAST_CHILD = "_lastChild";
    private static boolean DEFAULT_TRACE_EVALUATIONS = false;
    private static boolean DEFAULT_KEEP_LAST_EVALUATION = false;

    private static final Map<String, Object> RESERVED_KEYS = new HashMap<>(6);

    private Object root;
    private Object currentObject;
    private Node<C> currentNode;
    private boolean traceEvaluations = DEFAULT_TRACE_EVALUATIONS;
    private Evaluation<C> rootEvaluation;
    private Evaluation<C> currentEvaluation;
    private Evaluation<C> lastEvaluation;
    private boolean keepLastEvaluation = DEFAULT_KEEP_LAST_EVALUATION;
    private boolean ignoreReadMethods = DEFAULT_IGNORE_READ_METHODS;

    protected final Map<String, Object> internalContext;

    private final MemberAccess<C> memberAccess;
    private final ClassResolver<C> classResolver;
    private final TypeConverter<C> typeConverter;
    private final NodeGuard<C> nodeGuard;

    static {

        RESERVED_KEYS.put(ROOT_CONTEXT_KEY, null);
        RESERVED_KEYS.put(THIS_CONTEXT_KEY, null);
        RESERVED_KEYS.put(TRACE_EVALUATIONS_CONTEXT_KEY, null);
        RESERVED_KEYS.put(LAST_EVALUATION_CONTEXT_KEY, null);
        RESERVED_KEYS.put(KEEP_LAST_EVALUATION_CONTEXT_KEY, null);
        RESERVED_KEYS.put(IGNORE_READ_METHODS_CONTEXT_KEY, null);

        try {
            String property;
            if ((property = System.getProperty(PROPERTY_KEY_PREFIX + ".traceEvaluations")) != null) {
                DEFAULT_TRACE_EVALUATIONS = Boolean.parseBoolean(property.trim());
            }
            if ((property = System.getProperty(PROPERTY_KEY_PREFIX + ".keepLastEvaluation")) != null) {
                DEFAULT_KEEP_LAST_EVALUATION = Boolean.parseBoolean(property.trim());
            }
        } catch (SecurityException ex) {
            // restricted access environment, just keep defaults
        }
    }

    private final List<Class<?>> typeStack = new ArrayList<>(3);     // size 3 should be enough stack for most expressions
    private final List<Class<?>> accessorStack = new ArrayList<>(3); // size 3 should be enough stack for most expressions

    private int localReferenceCounter = 0;
    private Map<String, LocalReference> localReferenceMap = null;

    /**
     * Constructs a new OgnlContext with the given class resolver, type converter and member access.
     * If any of these parameters is null the default will be used, except <span class="strong">memberAccess which must be non-null</span>.
     *
     * @param classResolver the ClassResolver for a new OgnlContext.
     * @param typeConverter the TypeConverter for a new OgnlContext.
     * @param memberAccess  the MemberAccess for a new OgnlContext.  <span class="strong">Must be non-null</span>.
     * @deprecated use {@link OgnlContext(MemberAccess, ClassResolver, TypeConverter)} instead
     */
    @Deprecated(forRemoval = true)
    public OgnlContext(ClassResolver<C> classResolver, TypeConverter<C> typeConverter, MemberAccess<C> memberAccess) {
        this(memberAccess, classResolver, typeConverter, null);
    }

    public OgnlContext(MemberAccess<C> memberAccess, ClassResolver<C> classResolver, TypeConverter<C> typeConverter) {
        this(memberAccess, classResolver, typeConverter, null);
    }

    public OgnlContext(MemberAccess<C> memberAccess, ClassResolver<C> classResolver) {
        this(memberAccess, classResolver, null, null);
    }

    public OgnlContext(MemberAccess<C> memberAccess) {
        this(memberAccess, null, null, null);
    }

    /**
     * Constructs a new OgnlContext with the given member access, class resolver, type converter and values.
     * If any of these parameters is null the default will be used, except <span class="strong">memberAccess which must be non-null</span>.
     *
     * @param memberAccess   the MemberAccess for a new OgnlContext.  <span class="strong">Must be non-null</span>.
     * @param classResolver  the ClassResolver for a new OgnlContext.
     * @param typeConverter  the TypeConverter for a new OgnlContext.
     * @param initialContext the initial context of values to provide for a new OgnlContext.
     */
    public OgnlContext(MemberAccess<C> memberAccess, ClassResolver<C> classResolver, TypeConverter<C> typeConverter, Map<String, Object> initialContext) {
        this(memberAccess, classResolver, typeConverter, initialContext, null);
    }

    /**
     * Constructs a new OgnlContext with the given member access, class resolver, type converter, values and
     * node guard.
     * If any of these parameters is null the default will be used, except <span class="strong">memberAccess which must be non-null</span>.
     *
     * @param memberAccess     the MemberAccess for a new OgnlContext.  <span class="strong">Must be non-null</span>.
     * @param classResolver    the ClassResolver for a new OgnlContext.
     * @param typeConverter    the TypeConverter for a new OgnlContext.
     * @param initialContext   the initial context of values to provide for a new OgnlContext.
     * @param nodeGuard        the NodeGuard for a new OgnlContext. When null, the guard of
     *                         {@code initialContext} is kept if it is an OgnlContext that has one;
     *                         otherwise the new context has none.
     */
    public OgnlContext(MemberAccess<C> memberAccess, ClassResolver<C> classResolver, TypeConverter<C> typeConverter, Map<String, Object> initialContext, NodeGuard<C> nodeGuard) {
        if (memberAccess != null) {
            this.memberAccess = memberAccess;
        } else {
            throw new IllegalArgumentException("MemberAccess implementation must be provided - null not permitted!");
        }

        this.classResolver = Objects.requireNonNullElseGet(classResolver, DefaultClassResolver::new);
        this.typeConverter = Objects.requireNonNullElseGet(typeConverter, DefaultTypeConverter::new);

        if (initialContext == null) {
            this.internalContext = new HashMap<>(23);
        } else {
            this.internalContext = new HashMap<>(initialContext);
        }

        if (nodeGuard == null && initialContext instanceof OgnlContext) {
            @SuppressWarnings("unchecked")
            OgnlContext<C> parent = (OgnlContext<C>) initialContext;
            this.nodeGuard = parent.getNodeGuard();
        } else {
            this.nodeGuard = nodeGuard;
        }
    }

    /**
     * Set (put) the provided value map content into the existing values Map for this OgnlContext.
     *
     * @param values a Map of additional values to put into this OgnlContext.
     */
    public void setValues(Map<String, Object> values) {
        for (String k : values.keySet()) {
            put(k, values.get(k));
        }
    }

    /**
     * Similar to {@link #setValues(Map)} but returns the current instance of {@link OgnlContext}
     * @param values a Map of values
     * @return the current instance of {@link OgnlContext}
     */
    @SuppressWarnings("unchecked")
    public C withValues(Map<String, Object> values) {
        this.setValues(values);
        return (C) this;
    }

    /**
     * Get the values Map for this OgnlContext.
     *
     * @return Map of values for this OgnlContext.
     */
    public Map<String, Object> getValues() {
        return internalContext;
    }

    public ClassResolver<C> getClassResolver() {
        return classResolver;
    }

    public TypeConverter<C> getTypeConverter() {
        return typeConverter;
    }

    public MemberAccess<C> getMemberAccess() {
        return memberAccess;
    }

    /**
     * @return the guard that decides which nodes an expression evaluated in this context may contain,
     * or null when there is none
     */
    public NodeGuard<C> getNodeGuard() {
        return nodeGuard;
    }

    /**
     * @deprecated use {@link #withRoot(Object)} instead
     */
    @Deprecated(forRemoval = true)
    public void setRoot(Object value) {
        this.withRoot(value);
    }

    public Object getRoot() {
        return root;
    }

    /**
     * @deprecated since OGNL 3.4.0, use {@link #isTraceEvaluations()}
     */
    @Deprecated
    public boolean getTraceEvaluations() {
        return isTraceEvaluations();
    }

    public boolean isTraceEvaluations() {
        return traceEvaluations;
    }

    public void setTraceEvaluations(boolean value) {
        traceEvaluations = value;
    }

    public Evaluation<C> getLastEvaluation() {
        return lastEvaluation;
    }

    public void setLastEvaluation(Evaluation<C> value) {
        lastEvaluation = value;
    }

    /**
     * @deprecated since OGNL 3.4.0, use {@link #isKeepLastEvaluation()}
     */
    @Deprecated
    public boolean getKeepLastEvaluation() {
        return isKeepLastEvaluation();
    }

    /**
     * Returns true if the last evaluation that was done on this context is retained and available
     * through <code>getLastEvaluation()</code>. The default is true.
     *
     * @return true if the last evaluation for this context is retained and available through <code>getLastEvaluation()</code>, false otherwise.
     */
    public boolean isKeepLastEvaluation() {
        return keepLastEvaluation;
    }

    /**
     * Sets whether the last evaluation that was done on this context is retained and available
     * through <code>getLastEvaluation()</code>. The default is true.
     *
     * @param value true if the last evaluation for this context should be retained and available through <code>getLastEvaluation()</code>, false otherwise.
     */
    public void setKeepLastEvaluation(boolean value) {
        keepLastEvaluation = value;
    }


    /**
     * Returns true if read methods of properties are ignored when accessing properties. The default is false.
     *
     * @return true if read methods of properties are ignored when accessing properties, false otherwise.
     */
    public boolean isIgnoreReadMethods() {
        return ignoreReadMethods;
    }


    /**
     * Sets read methods of properties are ignored when accessing properties. The default is false.
     *
     * @param value true if read methods of properties are ignored when accessing properties, false otherwise.
     */
    public void setIgnoreReadMethods(boolean value) {
        this.ignoreReadMethods = value;
    }

    public void setCurrentObject(Object value) {
        currentObject = value;
    }

    public Object getCurrentObject() {
        return currentObject;
    }

    public void setCurrentAccessor(Class<?> type) {
        accessorStack.add(type);
    }

    public Class<?> getCurrentAccessor() {
        if (accessorStack.isEmpty())
            return null;

        return accessorStack.get(accessorStack.size() - 1);
    }

    public Class<?> getPreviousAccessor() {
        if (accessorStack.isEmpty())
            return null;

        if (accessorStack.size() > 1)
            return accessorStack.get(accessorStack.size() - 2);
        else
            return null;
    }

    public Class<?> getFirstAccessor() {
        if (accessorStack.isEmpty())
            return null;

        return accessorStack.get(0);
    }

    /**
     * Gets the current class type being evaluated on the stack, as set by {@link #setCurrentType(Class)}.
     *
     * @return The current object type, may be null.
     */
    public Class<?> getCurrentType() {
        if (typeStack.isEmpty())
            return null;

        return typeStack.get(typeStack.size() - 1);
    }

    public void setCurrentType(Class<?> type) {
        typeStack.add(type);
    }

    /**
     * Represents the last known object type on the evaluation stack, will be the value of
     * the last known {@link #getCurrentType()}.
     *
     * @return The previous type of object on the stack, may be null.
     */
    public Class<?> getPreviousType() {
        if (typeStack.isEmpty())
            return null;

        if (typeStack.size() > 1)
            return typeStack.get(typeStack.size() - 2);
        else
            return null;
    }

    public void setPreviousType(Class<?> type) {
        if (typeStack.isEmpty() || typeStack.size() < 2)
            return;

        typeStack.set(typeStack.size() - 2, type);
    }

    public Class<?> getFirstType() {
        if (typeStack.isEmpty())
            return null;

        return typeStack.get(0);
    }

    public void setCurrentNode(Node<C> value) {
        currentNode = value;
    }

    public Node<C> getCurrentNode() {
        return currentNode;
    }

    /**
     * Gets the current Evaluation from the top of the stack. This is the Evaluation that is in
     * process of evaluating.
     *
     * @return the current Evaluation from the top of the stack (being evaluated).
     */
    public Evaluation<C> getCurrentEvaluation() {
        return currentEvaluation;
    }

    public void setCurrentEvaluation(Evaluation<C> value) {
        currentEvaluation = value;
    }

    /**
     * Gets the root of the evaluation stack. This Evaluation contains the node representing the
     * root expression and the source is the root source object.
     *
     * @return the root Evaluation from the stack (the root expression node).
     */
    public Evaluation<C> getRootEvaluation() {
        return rootEvaluation;
    }

    public void setRootEvaluation(Evaluation<C> value) {
        rootEvaluation = value;
    }

    /**
     * Returns the Evaluation at the relative index given. This should be zero or a negative number
     * as a relative reference back up the evaluation stack. Therefore getEvaluation(0) returns the
     * current Evaluation.
     *
     * @param relativeIndex the relative index for the Evaluation to retrieve from the stack (with 0 being the current Evaluation).  relativeIndex should be &lt;= 0.
     * @return the Evaluation at relativeIndex, or null if relativeIndex is &gt; 0.
     */
    public Evaluation<C> getEvaluation(int relativeIndex) {
        Evaluation<C> result = null;

        if (relativeIndex <= 0) {
            result = currentEvaluation;
            while ((++relativeIndex < 0) && (result != null)) {
                result = result.getParent();
            }
        }
        return result;
    }

    /**
     * Pushes a new Evaluation onto the stack. This is done before a node evaluates. When evaluation
     * is complete it should be popped from the stack via <code>popEvaluation()</code>.
     *
     * @param value the Evaluation to push onto the stack.
     */
    public void pushEvaluation(Evaluation<C> value) {
        if (currentEvaluation != null) {
            currentEvaluation.addChild(value);
        } else {
            setRootEvaluation(value);
        }
        setCurrentEvaluation(value);
    }

    /**
     * Pops the current Evaluation off of the top of the stack. This is done after a node has
     * completed its evaluation.
     *
     * @return the Evaluation popped from the top of the stack.
     */
    public Evaluation<C> popEvaluation() {
        Evaluation<C> result;

        result = currentEvaluation;
        setCurrentEvaluation(result.getParent());
        if (currentEvaluation == null) {
            setLastEvaluation(isKeepLastEvaluation() ? result : null);
            setRootEvaluation(null);
            setCurrentNode(null);
        }
        return result;
    }

    public int incrementLocalReferenceCounter() {
        return ++localReferenceCounter;
    }

    public void addLocalReference(String key, LocalReference reference) {
        if (localReferenceMap == null) {
            localReferenceMap = new LinkedHashMap<>();
        }

        localReferenceMap.put(key, reference);
    }

    public Map<String, LocalReference> getLocalReferences() {
        return localReferenceMap;
    }

    /* ================= Map interface ================= */
    @Override
    public int size() {
        return internalContext.size();
    }

    @Override
    public boolean isEmpty() {
        return internalContext.isEmpty();
    }

    @Override
    public boolean containsKey(Object key) {
        return internalContext.containsKey(key);
    }

    @Override
    public boolean containsValue(Object value) {
        return internalContext.containsValue(value);
    }

    @Override
    public Object get(Object key) {
        if (key == null) {
            return null;
        }
        Object result;
        String strKey = key.toString();

        if (RESERVED_KEYS.containsKey(strKey)) {
            switch (strKey) {
                case OgnlContext.THIS_CONTEXT_KEY:
                    result = getCurrentObject();
                    break;
                case OgnlContext.ROOT_CONTEXT_KEY:
                    result = getRoot();
                    break;
                case OgnlContext.TRACE_EVALUATIONS_CONTEXT_KEY:
                    result = isTraceEvaluations() ? Boolean.TRUE : Boolean.FALSE;
                    break;
                case OgnlContext.LAST_EVALUATION_CONTEXT_KEY:
                    result = getLastEvaluation();
                    break;
                case OgnlContext.KEEP_LAST_EVALUATION_CONTEXT_KEY:
                    result = isKeepLastEvaluation() ? Boolean.TRUE : Boolean.FALSE;
                    break;
                case OgnlContext.IGNORE_READ_METHODS_CONTEXT_KEY:
                    result = isIgnoreReadMethods() ? Boolean.TRUE : Boolean.FALSE;
                    break;
                default:
                    throw new IllegalArgumentException("unknown reserved key '" + key + "'");
            }
        } else {
            result = internalContext.get(key);
        }
        return result;
    }

    @Override
    public Object put(String key, Object value) {
        Object result;

        if (RESERVED_KEYS.containsKey(key)) {
            switch (key) {
                case OgnlContext.THIS_CONTEXT_KEY:
                    result = getCurrentObject();
                    setCurrentObject(value);
                    break;
                case OgnlContext.ROOT_CONTEXT_KEY:
                    result = getRoot();
                    setRoot(value);
                    break;
                case OgnlContext.TRACE_EVALUATIONS_CONTEXT_KEY:
                    result = isTraceEvaluations() ? Boolean.TRUE : Boolean.FALSE;
                    setTraceEvaluations(OgnlOps.booleanValue(value));
                    break;
                case OgnlContext.LAST_EVALUATION_CONTEXT_KEY:
                    result = getLastEvaluation();
                    lastEvaluation = (Evaluation<C>) value;
                    break;
                case OgnlContext.KEEP_LAST_EVALUATION_CONTEXT_KEY:
                    result = isKeepLastEvaluation() ? Boolean.TRUE : Boolean.FALSE;
                    setKeepLastEvaluation(OgnlOps.booleanValue(value));
                    break;
                case OgnlContext.IGNORE_READ_METHODS_CONTEXT_KEY:
                    result = isIgnoreReadMethods() ? Boolean.TRUE : Boolean.FALSE;
                    setIgnoreReadMethods(OgnlOps.booleanValue(value));
                    break;
                default:
                    throw new IllegalArgumentException("unknown reserved key '" + key + "'");
            }
        } else {
            result = internalContext.put(key, value);
        }

        return result;
    }

    @Override
    public Object remove(Object key) {
        Object result;
        if (key == null) {
            return internalContext.remove(key);
        }

        String strKey = key.toString();
        if (RESERVED_KEYS.containsKey(strKey)) {
            switch (strKey) {
                case OgnlContext.THIS_CONTEXT_KEY:
                    result = getCurrentObject();
                    setCurrentObject(null);
                    break;
                case OgnlContext.ROOT_CONTEXT_KEY:
                    result = getRoot();
                    setRoot(null);
                    break;
                case OgnlContext.TRACE_EVALUATIONS_CONTEXT_KEY:
                    throw new IllegalArgumentException("Can't remove "
                            + OgnlContext.TRACE_EVALUATIONS_CONTEXT_KEY + " from context");
                case OgnlContext.LAST_EVALUATION_CONTEXT_KEY:
                    result = lastEvaluation;
                    setLastEvaluation(null);
                    break;
                case OgnlContext.KEEP_LAST_EVALUATION_CONTEXT_KEY:
                    throw new IllegalArgumentException("Can't remove "
                            + OgnlContext.KEEP_LAST_EVALUATION_CONTEXT_KEY + " from context");
                case OgnlContext.IGNORE_READ_METHODS_CONTEXT_KEY:
                    throw new IllegalArgumentException("Can't remove "
                            + OgnlContext.IGNORE_READ_METHODS_CONTEXT_KEY + " from context");
                default:
                    throw new IllegalArgumentException("Unknown reserved key '" + key + "'");
            }
        } else {
            result = internalContext.remove(key);
        }
        return result;
    }

    @Override
    public void putAll(Map<? extends String, ?> t) {
        for (Map.Entry<? extends String, ?> entry : t.entrySet()) {
            put(entry.getKey(), entry.getValue());
        }
    }

    @Override
    public void clear() {
        internalContext.clear();
        typeStack.clear();
        accessorStack.clear();

        localReferenceCounter = 0;
        if (localReferenceMap != null) {
            localReferenceMap.clear();
        }

        setRoot(null);
        setCurrentObject(null);
        setRootEvaluation(null);
        setCurrentEvaluation(null);
        setLastEvaluation(null);
        setCurrentNode(null);
    }

    @Override
    public Set<String> keySet() {
        return Collections.unmodifiableSet(internalContext.keySet());
    }

    public Collection<Object> values() {
        return Collections.unmodifiableCollection(internalContext.values());
    }

    @Override
    public Set<Entry<String, Object>> entrySet() {
        return Collections.unmodifiableSet(internalContext.entrySet());
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof OgnlContext)) {
            return false;
        }
        @SuppressWarnings("rawtypes")
        OgnlContext<?> otherContext = (OgnlContext) other;
        return internalContext.equals(otherContext.internalContext);
    }

    @Override
    public int hashCode() {
        return internalContext.hashCode();
    }

    public C withRoot(Object value) {
        root = value;
        accessorStack.clear();
        typeStack.clear();
        currentObject = value;

        if (currentObject != null) {
            setCurrentType(currentObject.getClass());
        }

        return (C) this;
    }

    public static class Builder<C extends OgnlContext<C>> {
        private final Function<Builder<C>, C> provider;

        private Object root;
        private MemberAccess<C> memberAccess;
        private ClassResolver<C> classResolver;
        private TypeConverter<C> typeConverter;
        private NodeGuard<C> nodeGuard;
        private Map<String, Object> initialContext;

        public Builder(Function<Builder<C>, C> provider) {
            this.provider = provider;
        }

        public Builder<C> withMemberAccess(MemberAccess<C> memberAccess) {
            if (memberAccess == null) {
                throw new IllegalArgumentException("MemberAccess is required");
            }
            this.memberAccess = memberAccess;
            return this;
        }

        public Builder<C> withClassResolver(ClassResolver<C> classResolver) {
            this.classResolver = classResolver;
            return this;
        }

        public Builder<C> withTypeConverter(TypeConverter<C> converter) {
            this.typeConverter = converter;
            return this;
        }

        public Builder<C> withNodeGuard(NodeGuard<C> nodeGuard) {
            this.nodeGuard = nodeGuard;
            return this;
        }

        public Builder<C> withRoot(Object value) {
            root = value;
            return this;
        }

        public Builder<C> withInitialContext(Map<String, Object> initialContext) {
            this.initialContext = initialContext;
            return this;
        }

        public MemberAccess<C> getMemberAccess() {
            return memberAccess;
        }

        public ClassResolver<C> getClassResolver() {
            return classResolver;
        }

        public TypeConverter<C> getTypeConverter() {
            return typeConverter;
        }

        public NodeGuard<C> getNodeGuard() {
            return nodeGuard;
        }

        public Map<String, Object> getInitialContext() {
            return initialContext;
        }

        public Object getRoot() {
            return root;
        }

        public C build() {
            return provider.apply(this);
        }
    }
}
