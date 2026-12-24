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

import ognl.enhance.ExpressionCompiler;
import ognl.enhance.OgnlExpressionCompiler;
import ognl.internal.CacheException;
import ognl.internal.MethodList;
import ognl.internal.entry.DeclaredMethodCacheEntry;
import ognl.internal.entry.GenericMethodParameterTypeCacheEntry;
import ognl.internal.entry.PermissionCacheEntry;
import ognl.security.OgnlSecurityManagerFactory;
import ognl.security.UserMethod;

import java.beans.BeanInfo;
import java.beans.IndexedPropertyDescriptor;
import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.beans.MethodDescriptor;
import java.beans.PropertyDescriptor;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Proxy;
import java.security.AccessControlContext;
import java.security.AccessController;
import java.security.Permission;
import java.security.Permissions;
import java.security.PrivilegedActionException;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/**
 * Utility class used by internal OGNL API to do various things like:
 *
 * <ul>
 * <li>Handles majority of reflection logic / caching. </li>
 * <li>Utility methods for casting strings / various numeric types used by {@link OgnlExpressionCompiler}.</li>
 * <li>Core runtime configuration point for setting/using global {@link TypeConverter} / {@link OgnlExpressionCompiler} /
 * {@link NullHandler} instances / etc.. </li>
 * </ul>
 */
public class OgnlRuntime {

    /**
     * Constant expression used to indicate that a given method / property couldn't be found
     * during reflection operations.
     */
    public static final Object NotFound = new Object();
    public static final Object[] NoArguments = new Object[]{};

    /**
     * Token returned by TypeConverter for no conversion possible
     */
    public static final Object NoConversionPossible = "ognl.NoConversionPossible";

    /**
     * Not an indexed property
     */
    public static int INDEXED_PROPERTY_NONE = 0;
    /**
     * JavaBeans IndexedProperty
     */
    public static int INDEXED_PROPERTY_INT = 1;
    /**
     * OGNL ObjectIndexedProperty
     */
    public static int INDEXED_PROPERTY_OBJECT = 2;

    /**
     * Constant string representation of null string.
     */
    public static final String NULL_STRING = "" + null;

    /**
     * Java beans standard set method prefix.
     */
    public static final String SET_PREFIX = "set";

    /**
     * Java beans standard get method prefix.
     */
    public static final String GET_PREFIX = "get";

    /**
     * Java beans standard {@code is<Foo>} boolean getter prefix.
     */
    public static final String IS_PREFIX = "is";

    /**
     * Prefix padding for hexadecimal numbers to HEX_LENGTH.
     */
    private static final Map<Integer, String> HEX_PADDING = new HashMap<>();

    private static final int HEX_LENGTH = 8;

    /**
     * Returned by <CODE>getUniqueDescriptor()</CODE> when the object is <CODE>null</CODE>.
     */
    private static final String NULL_OBJECT_STRING = "<null>";

    /**
     * Control usage of JDK9+ access handler using the JVM option:
     * -Dognl.UseJDK9PlusAccessHandler=true
     * -Dognl.UseJDK9PlusAccessHandler=false
     * <p>
     * Note: Set to "true" to allow the new JDK9 and later behaviour, <b>provided a newer JDK9+
     * is detected</b>.  By default the standard pre-JDK9 AccessHandler will be used even when
     * running on JDK9+, so users must "opt-in" in order to enable the alternate JDK9+ AccessHandler.
     * Using the JDK9PlusAccessHandler <b>may</b> avoid / mask JDK9+ warnings of the form:
     * "WARNING: Illegal reflective access by ognl.OgnlRuntime"
     * or provide an alternative  when running in environments set with "--illegal-access=deny".
     * <p>
     * Note:  The default behaviour is to use the standard pre-JDK9 access handler.
     * Using the "false" value has the same effect as omitting the option completely.
     * <p>
     * Warning: Users are <b>strongly advised</b> to review their code and confirm they really
     * need the AccessHandler modifying access levels, looking at alternatives to avoid that need.
     */
    static final String USE_JDK9PLUS_ACCESS_HANDLER = "ognl.UseJDK9PlusAccessHandler";

    /**
     * Control usage of "stricter" invocation processing by invokeMethod() using the JVM options:
     * -Dognl.UseStricterInvocation=true
     * -Dognl.UseStricterInvocation=false
     * <p>
     * Note: Using the "true" value has the same effect as omitting the option completely.
     * The default behaviour is to use the "stricter" invocation processing.
     * Using the "false" value reverts to the older "less strict" invocation processing
     * (in the event the "stricter" processing causes issues for existing applications).
     */
    static final String USE_STRICTER_INVOCATION = "ognl.UseStricterInvocation";

    /**
     * Hold environment flag state associated with USE_JDK9PLUS_ACESS_HANDLER.
     * Default: false (if not set)
     */
    private static final boolean _useJDK9PlusAccessHandler;

    static {
        boolean initialFlagState = false;
        try {
            final String propertyString = System.getProperty(USE_JDK9PLUS_ACCESS_HANDLER);
            if (propertyString != null && propertyString.length() > 0) {
                initialFlagState = Boolean.parseBoolean(propertyString);
            }
        } catch (Exception ex) {
            // Unavailable (SecurityException, etc.)
        }
        _useJDK9PlusAccessHandler = initialFlagState;
    }

    /**
     * Hold environment flag state associated with USE_STRICTER_INVOCATION.
     * Default: true (if not set)
     */
    private static final boolean _useStricterInvocation;

    static {
        boolean initialFlagState = true;
        try {
            final String propertyString = System.getProperty(USE_STRICTER_INVOCATION);
            if (propertyString != null && propertyString.length() > 0) {
                initialFlagState = Boolean.parseBoolean(propertyString);
            }
        } catch (Exception ex) {
            // Unavailable (SecurityException, etc.)
        }
        _useStricterInvocation = initialFlagState;
    }

    /*
     * Attempt to detect the system-reported Major Java Version (e.g. 5, 7, 11).
     */
    private static final int _majorJavaVersion = detectMajorJavaVersion();
    private static final boolean _jdk9Plus = _majorJavaVersion >= 9;

    /*
     * Assign an accessibility modification mechanism, based on Major Java Version and Java option flag
     *   flag {@link OgnlRuntime#USE_JDK9PLUS_ACCESS_HANDLER}.
     *
     * Note: Will use the standard Pre-JDK9 accessibility modification mechanism unless OGNL is running
     *   on JDK9+ and the Java option flag has also been set true.
     */
    private static final AccessibleObjectHandler _accessibleObjectHandler;

    static {
        _accessibleObjectHandler = usingJDK9PlusAccessHandler() ? AccessibleObjectHandlerJDK9Plus.createHandler() :
                AccessibleObjectHandlerPreJDK9.createHandler();
    }

    /**
     * Private references for use in blocking direct invocation by invokeMethod().
     */
    private static final Method SYS_CONSOLE_REF;
    private static final Method SYS_EXIT_REF;
    private static final Method AO_SETACCESSIBLE_REF;
    private static final Method AO_SETACCESSIBLE_ARR_REF;

    /*
     * Initialize the Method references used for blocking usage within invokeMethod().
     */
    static {
        Method setAccessibleMethod = null;
        Method setAccessibleMethodArray = null;
        Method systemExitMethod = null;
        Method systemConsoleMethod = null;
        try {
            setAccessibleMethod = AccessibleObject.class.getMethod("setAccessible", boolean.class);
        } catch (NoSuchMethodException nsme) {
            // Should not happen.  To debug, uncomment the next line.
            //throw new IllegalStateException("OgnlRuntime initialization missing setAccessible method", nsme);
        } catch (SecurityException se) {
            // May be blocked by existing SecurityManager.  To debug, uncomment the next line.
            //throw new SecurityException("OgnlRuntime initialization cannot access setAccessible method", se);
        } finally {
            AO_SETACCESSIBLE_REF = setAccessibleMethod;
        }

        try {
            setAccessibleMethodArray = AccessibleObject.class.getMethod("setAccessible", AccessibleObject[].class, boolean.class);
        } catch (NoSuchMethodException nsme) {
            // Should not happen.  To debug, uncomment the next line.
            //throw new IllegalStateException("OgnlRuntime initialization missing setAccessible method", nsme);
        } catch (SecurityException se) {
            // May be blocked by existing SecurityManager.  To debug, uncomment the next line.
            //throw new SecurityException("OgnlRuntime initialization cannot access setAccessible method", se);
        } finally {
            AO_SETACCESSIBLE_ARR_REF = setAccessibleMethodArray;
        }

        try {
            systemExitMethod = System.class.getMethod("exit", int.class);
        } catch (NoSuchMethodException nsme) {
            // Should not happen.  To debug, uncomment the next line.
            //throw new IllegalStateException("OgnlRuntime initialization missing exit method", nsme);
        } catch (SecurityException se) {
            // May be blocked by existing SecurityManager.  To debug, uncomment the next line.
            //throw new SecurityException("OgnlRuntime initialization cannot access exit method", se);
        } finally {
            SYS_EXIT_REF = systemExitMethod;
        }

        try {
            systemConsoleMethod = System.class.getMethod("console");  // Not available in JDK 1.5 or earlier
        } catch (NoSuchMethodException nsme) {
            // May happen for JDK 1.5 and earlier.  To debug, uncomment the next line.
            //throw new IllegalStateException("OgnlRuntime initialization missing console method", nsme);
        } catch (SecurityException se) {
            // May be blocked by existing SecurityManager.  To debug, uncomment the next line.
            //throw new SecurityException("OgnlRuntime initialization cannot access console method", se);
        } finally {
            SYS_CONSOLE_REF = systemConsoleMethod;
        }
    }

    /**
     * Control usage of the OGNL Security Manager using the JVM option:
     * -Dognl.security.manager=true  (or any non-null value other than 'disable')
     * <p>
     * Omit '-Dognl.security.manager=' or nullify the property to disable the feature.
     * <p>
     * To forcibly disable the feature (only possible at OGNL Library initialization, use the option:
     * -Dognl.security.manager=forceDisableOnInit
     * <p>
     * Users that have their own Security Manager implementations and no intention to use the OGNL SecurityManager
     * sandbox may choose to use the 'forceDisableOnInit' flag option for performance reasons (avoiding overhead
     * involving the system property security checks - when that feature will not be used).
     *
     * @deprecated will removed in 3.5.x
     */
    @Deprecated
    static final String OGNL_SECURITY_MANAGER = "ognl.security.manager";
    static final String OGNL_SM_FORCE_DISABLE_ON_INIT = "forceDisableOnInit";

    /**
     * Hold environment flag state associated with OGNL_SECURITY_MANAGER.  See
     * {@link OgnlRuntime#OGNL_SECURITY_MANAGER} for more details.
     * Default: false (if not set).
     *
     * @deprecated will be removed in 3.5.x
     */
    @Deprecated
    private static final boolean _disableOgnlSecurityManagerOnInit;

    static {
        boolean initialFlagState = false;
        try {
            final String propertyString = System.getProperty(OGNL_SECURITY_MANAGER);
            if (propertyString != null && propertyString.length() > 0) {
                initialFlagState = OGNL_SM_FORCE_DISABLE_ON_INIT.equalsIgnoreCase(propertyString);
            }
        } catch (Exception ex) {
            // Unavailable (SecurityException, etc.)
        }
        _disableOgnlSecurityManagerOnInit = initialFlagState;
    }

    /**
     * Allow users to revert to the old "first match" lookup for getters/setters by OGNL using the JVM options:
     * -Dognl.UseFirstMatchGetSetLookup=true
     * -Dognl.UseFirstMatchGetSetLookup=false
     * <p>
     * Note: Using the "false" value has the same effect as omitting the option completely.
     * The default behaviour is to use the "best match" lookup for getters/setters.
     * Using the "true" value reverts to the older "first match" lookup for getters/setters
     * (in the event the "best match" processing causes issues for existing applications).
     */
    static final String USE_FIRSTMATCH_GETSET_LOOKUP = "ognl.UseFirstMatchGetSetLookup";

    /**
     * Hold environment flag state associated with USE_FIRSTMATCH_GETSET_LOOKUP.
     * Default: false (if not set)
     */
    private static final boolean _useFirstMatchGetSetLookup;

    static {
        boolean initialFlagState = false;
        try {
            final String propertyString = System.getProperty(USE_FIRSTMATCH_GETSET_LOOKUP);
            if (propertyString != null && propertyString.length() > 0) {
                initialFlagState = Boolean.parseBoolean(propertyString);
            }
        } catch (Exception ex) {
            // Unavailable (SecurityException, etc.)
        }
        _useFirstMatchGetSetLookup = initialFlagState;
    }

    static final OgnlCache cache = new OgnlCache();

    private static final PrimitiveTypes primitiveTypes = new PrimitiveTypes();
    private static final PrimitiveDefaults primitiveDefaults = new PrimitiveDefaults();

    /**
     * @deprecated will be removed in 3.5.x
     */
    @Deprecated
    static SecurityManager securityManager = System.getSecurityManager();
    static final EvaluationPool _evaluationPool = new EvaluationPool();

    /**
     * A property lookup cache drops the names it holds for a class when that class reaches this many. Unknown
     * names are cached too, so without a limit the caches grow with every name ever looked up.
     */
    static final int MAX_CACHED_NAMES_PER_CLASS = 1000;

    static final ClassPropertyMethodCache cacheSetMethod = new ClassPropertyMethodCache();
    static final ClassPropertyMethodCache cacheGetMethod = new ClassPropertyMethodCache();
    static final ClassPropertyMethodCache cacheReadMethod = new ClassPropertyMethodCache();

    private static final AtomicReference<PropertyResolver> propertyResolver =
            new AtomicReference<>(DefaultPropertyResolver.INSTANCE);

    static {
        cache.register(cacheSetMethod::clear);
        cache.register(cacheGetMethod::clear);
        cache.register(cacheReadMethod::clear);
    }

    /**
     * Expression compiler used by {@link Ognl#compileExpression(OgnlContext, Object, String)} calls.
     */
    private static final AtomicReference<OgnlExpressionCompiler> compiler = new AtomicReference<>();

    private static final String JAVASSIST_MISSING = "Compiled mode needs org.javassist:javassist on the classpath";

    /**
     * Used to provide primitive type equivalent conversions into and out of native / object types.
     */
    private static final PrimitiveWrapperClasses primitiveWrapperClasses = new PrimitiveWrapperClasses();

    /**
     * Constant strings for casting different primitive types.
     */
    private static final NumericCasts numericCasts = new NumericCasts();

    /**
     * Constant strings for getting the primitive value of different native types on the generic {@link Number} object
     * interface. (or the less generic BigDecimal/BigInteger types)
     */
    private static final NumericValues numericValues = new NumericValues();

    /**
     * Numeric primitive literal string expressions.
     */
    private static final NumericLiterals numericLiterals = new NumericLiterals();

    private static final NumericDefaults numericDefaults = new NumericDefaults();

    private static final Class<?>[] EMPTY_CLASS_ARRAY = new Class[0];

    static {
        PropertyAccessor p = new ArrayPropertyAccessor();

        setPropertyAccessor(Object.class, new ObjectPropertyAccessor());
        setPropertyAccessor(byte[].class, p);
        setPropertyAccessor(short[].class, p);
        setPropertyAccessor(char[].class, p);
        setPropertyAccessor(int[].class, p);
        setPropertyAccessor(long[].class, p);
        setPropertyAccessor(float[].class, p);
        setPropertyAccessor(double[].class, p);
        setPropertyAccessor(Object[].class, p);
        setPropertyAccessor(List.class, new ListPropertyAccessor());
        setPropertyAccessor(Map.class, new MapPropertyAccessor());
        setPropertyAccessor(Set.class, new SetPropertyAccessor());
        setPropertyAccessor(Iterator.class, new IteratorPropertyAccessor());
        setPropertyAccessor(Enumeration.class, new EnumerationPropertyAccessor());

        ElementsAccessor e = new ArrayElementsAccessor();

        setElementsAccessor(Object.class, new ObjectElementsAccessor());
        setElementsAccessor(byte[].class, e);
        setElementsAccessor(short[].class, e);
        setElementsAccessor(char[].class, e);
        setElementsAccessor(int[].class, e);
        setElementsAccessor(long[].class, e);
        setElementsAccessor(float[].class, e);
        setElementsAccessor(double[].class, e);
        setElementsAccessor(Object[].class, e);
        setElementsAccessor(Collection.class, new CollectionElementsAccessor());
        setElementsAccessor(Map.class, new MapElementsAccessor());
        setElementsAccessor(Iterator.class, new IteratorElementsAccessor());
        setElementsAccessor(Enumeration.class, new EnumerationElementsAccessor());
        setElementsAccessor(Number.class, new NumberElementsAccessor());

        NullHandler nh = new ObjectNullHandler();

        setNullHandler(Object.class, nh);
        setNullHandler(byte[].class, nh);
        setNullHandler(short[].class, nh);
        setNullHandler(char[].class, nh);
        setNullHandler(int[].class, nh);
        setNullHandler(long[].class, nh);
        setNullHandler(float[].class, nh);
        setNullHandler(double[].class, nh);
        setNullHandler(Object[].class, nh);

        MethodAccessor ma = new ObjectMethodAccessor();

        setMethodAccessor(Object.class, ma);
        setMethodAccessor(byte[].class, ma);
        setMethodAccessor(short[].class, ma);
        setMethodAccessor(char[].class, ma);
        setMethodAccessor(int[].class, ma);
        setMethodAccessor(long[].class, ma);
        setMethodAccessor(float[].class, ma);
        setMethodAccessor(double[].class, ma);
        setMethodAccessor(Object[].class, ma);
    }

    /**
     * Clears all of the cached reflection information normally used
     * to improve the speed of expressions that operate on the same classes
     * or are executed multiple times. Registered accessors and null handlers are kept.
     * Entries stay until this method is called, except that a class with 1000 cached property names in a
     * property lookup cache starts over there.
     *
     * <p>
     * <strong>Warning:</strong> Calling this too often can be a huge performance
     * drain on your expressions - use with care.
     * </p>
     */
    public static void clearCache() {
        cache.clear();
        PropertyResolution.clear();
    }

    /**
     * Same as {@link OgnlRuntime#clearCache()}, which now also empties the caches this method used to
     * clear on its own.
     *
     * <p>
     * <strong>Warning:</strong> Calling this method too often can be a huge performance
     * drain on your expressions - use with care.
     * </p>
     *
     * @since 3.1.25
     */
    public static void clearAdditionalCache() {
        clearCache();
    }

    /**
     * Installs the resolver that decides which members OGNL may use for a property name.
     * <p>
     * The resolver is global per OGNL classloader: applications sharing one OGNL jar share it. Install it before the
     * first evaluation. A late install leaks: expressions compiled earlier keep the members they captured, and an
     * evaluation already holding a candidate list from the old resolver finishes with it. The static field keeps the
     * resolver and its class loader reachable; call {@code setPropertyResolver(null)} on undeploy.
     * <p>
     * Compiled expressions ({@link Ognl#compileExpression}) do not consult the resolver: compiled mode is frozen on
     * the 3.4.x line, so a compiled expression may use a member the resolver does not offer. Only interpreted
     * evaluation and {@link #firstUsableCandidate} follow it.
     * <p>
     * Under a custom resolver, interpreted indexed access checks the overload the full overload set selects, then the
     * {@link MethodAccessor} selects again: the {@link TypeConverter} must convert deterministically, and a custom
     * {@code MethodAccessor} is trusted to invoke the overload it is asked for.
     *
     * @param resolver the resolver to install, or {@code null} to restore {@link DefaultPropertyResolver#INSTANCE}
     * @since 3.4.18
     */
    public static void setPropertyResolver(PropertyResolver resolver) {
        propertyResolver.set(resolver == null ? DefaultPropertyResolver.INSTANCE : resolver);
        PropertyResolution.clear();
    }

    /**
     * @return the installed resolver, {@link DefaultPropertyResolver#INSTANCE} unless another one was installed
     * @since 3.4.18
     */
    public static PropertyResolver getPropertyResolver() {
        return propertyResolver.get();
    }

    /**
     * Get the Major Java Version detected by OGNL.
     *
     * @return Detected Major Java Version, or 5 (minimum supported version for OGNL) if unable to detect.
     */
    public static int getMajorJavaVersion() {
        return _majorJavaVersion;
    }

    /**
     * Check if the detected Major Java Version is 9 or higher (JDK 9+).
     *
     * @return Return true if the Detected Major Java version is 9 or higher, otherwise false.
     * @deprecated since 3.4.6, forRemoval = true
     */
    @Deprecated
    public static boolean isJdk9Plus() {
        return _jdk9Plus;
    }

    public static String getNumericValueGetter(Class<?> type) {
        return numericValues.get(type);
    }

    public static Class<?> getPrimitiveWrapperClass(Class<?> primitiveClass) {
        return primitiveWrapperClasses.get(primitiveClass);
    }

    public static String getNumericCast(Class<? extends Number> type) {
        return numericCasts.get(type);
    }

    public static String getNumericLiteral(Class<?> type) {
        return numericLiterals.get(type);
    }

    public static void setCompiler(OgnlExpressionCompiler compiler) {
        OgnlRuntime.compiler.set(compiler);
        // The cached interface classes are answers of the previous compiler
        cache.clearInterfaceClassCache();
    }

    static boolean hasCompiler() {
        return compiler.get() != null;
    }

    /**
     * @return the installed compiler, creating the default {@link ExpressionCompiler} on first use.
     * @throws IllegalStateException if no compiler is installed and javassist cannot be loaded.
     */
    public static OgnlExpressionCompiler getCompiler() {
        OgnlExpressionCompiler current = compiler.get();
        if (current != null) {
            return current;
        }
        return compiler.updateAndGet(installed -> installed != null ? installed : createDefaultCompiler());
    }

    private static OgnlExpressionCompiler createDefaultCompiler() {
        try {
            Class.forName("javassist.ClassPool", false, OgnlRuntime.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError e) {
            throw new CompilerUnavailableException(JAVASSIST_MISSING, e);
        }
        try {
            return new ExpressionCompiler();
        } catch (RuntimeException | LinkageError e) {
            throw new CompilerUnavailableException("Javassist library cannot be loaded, is it restricted by runtime environment?", e);
        }
    }

    private static final class CompilerUnavailableException extends IllegalStateException {
        CompilerUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Same as calling {@link OgnlExpressionCompiler#getInterfaceClass(Class)} on the current compiler, but
     * remembering the result for each class in the {@link OgnlCache}. The answer only depends on the class and
     * on the compiler, and interpreted evaluation asks for it on every link of a property chain.
     *
     * @param clazz The class to find a compatible interface for.
     * @return what the installed compiler's {@code getInterfaceClass(clazz)} returns, or
     * {@link InterfaceClasses#of(Class)} while none is installed.
     */
    static Class<?> getInterfaceClass(Class<?> clazz) {
        return cache.getInterfaceClass(clazz);
    }

    /**
     * Asks the {@link NodeGuard} of the context about every node of the tree the given node belongs
     * to, unless that guard approved the tree before. Does nothing when the context has no guard.
     * <p>
     * OGNL calls this before it evaluates or compiles a tree. Code that processes nodes in another
     * way, such as a custom {@link OgnlExpressionCompiler}, calls it first to honour the guard.
     *
     * @param context the context whose guard decides
     * @param node    a node of the tree to check
     * @throws NodeNotAllowedException if the guard refuses a node of the tree
     */
    public static void requireAllowed(OgnlContext context, Node node) throws NodeNotAllowedException {
        NodeApproval.require(node, context);
    }

    public static void compileExpression(OgnlContext context, Node expression, Object root)
            throws Exception {
        NodeApproval.require(expression, context);
        OgnlExpressionCompiler current;
        try {
            current = getCompiler();
        } catch (CompilerUnavailableException e) {
            throw new OgnlException(e.getMessage(), e.getCause());
        }
        current.compileExpression(context, expression, root);
    }

    /**
     * Gets the "target" class of an object for looking up accessors that are registered on the
     * target. If the object is a Class object this will return the Class itself, else it will
     * return object's getClass() result.
     *
     * @param o the Object from which to retrieve its Class.
     * @return the Class of o.
     */
    public static Class<?> getTargetClass(Object o) {
        return (o == null) ? null : ((o instanceof Class) ? (Class<?>) o : o.getClass());
    }

    /**
     * Returns the base name (the class name without the package name prepended) of the object
     * given.
     *
     * @param o the Object from which to retrieve its base classname.
     * @return the base classname of o's Class.
     */
    public static String getBaseName(Object o) {
        return (o == null) ? null : getClassBaseName(o.getClass());
    }

    /**
     * Returns the base name (the class name without the package name prepended) of the class given.
     *
     * @param c the Class from which to retrieve its name.
     * @return the base classname of c.
     */
    public static String getClassBaseName(Class<?> c) {
        String s = c.getName();

        return s.substring(s.lastIndexOf('.') + 1);
    }

    public static String getClassName(Object o, boolean fullyQualified) {
        if (!(o instanceof Class)) {
            o = o.getClass();
        }

        return getClassName((Class<?>) o, fullyQualified);
    }

    public static String getClassName(Class<?> c, boolean fullyQualified) {
        return fullyQualified ? c.getName() : getClassBaseName(c);
    }

    /**
     * Returns the package name of the object's class.
     *
     * @param o the Object from which to retrieve its Class package name.
     * @return the package name of o's Class.
     */
    public static String getPackageName(Object o) {
        return (o == null) ? null : getClassPackageName(o.getClass());
    }

    /**
     * Returns the package name of the class given.
     *
     * @param c the Class from which to retrieve its package name.
     * @return the package name of c.
     */
    public static String getClassPackageName(Class<?> c) {
        String s = c.getName();
        int i = s.lastIndexOf('.');

        return (i < 0) ? null : s.substring(0, i);
    }

    /**
     * Returns a "pointer" string in the usual format for these things - 0x&lt;hex digits&gt;.
     *
     * @param num the int to convert into a "pointer" string in hex format.
     * @return the String representing num as a "pointer" string in hex format.
     */
    public static String getPointerString(int num) {
        StringBuilder result = new StringBuilder();
        String hex = Integer.toHexString(num), pad;
        Integer l = hex.length();

        // result.append(HEX_PREFIX);
        if ((pad = HEX_PADDING.get(l)) == null) {
            StringBuilder pb = new StringBuilder();

            for (int i = hex.length(); i < HEX_LENGTH; i++) {
                pb.append('0');
            }
            pad = new String(pb);
            HEX_PADDING.put(l, pad);
        }
        result.append(pad);
        result.append(hex);
        return new String(result);
    }

    /**
     * Returns a "pointer" string in the usual format for these things - 0x&lt;hex digits&gt; for the
     * object given. This will always return a unique value for each object.
     *
     * @param o the Object to convert into a "pointer" string in hex format.
     * @return the String representing o as a "pointer" string in hex format.
     */
    public static String getPointerString(Object o) {
        return getPointerString((o == null) ? 0 : System.identityHashCode(o));
    }

    /**
     * Returns a unique descriptor string that includes the object's class and a unique integer
     * identifier. If fullyQualified is true then the class name will be fully qualified to include
     * the package name, else it will be just the class' base name.
     *
     * @param object         the Object for which a unique descriptor string is desired.
     * @param fullyQualified true if the descriptor string is fully-qualified (package name), false for just the Class' base name.
     * @return the unique descriptor String for the object, qualified as per fullyQualified parameter.
     */
    public static String getUniqueDescriptor(Object object, boolean fullyQualified) {
        StringBuilder result = new StringBuilder();

        if (object != null) {
            if (object instanceof Proxy) {
                Class<?> interfaceClass = object.getClass().getInterfaces()[0];

                result.append(getClassName(interfaceClass, fullyQualified));
                result.append('^');
                object = Proxy.getInvocationHandler(object);
            }
            result.append(getClassName(object, fullyQualified));
            result.append('@');
            result.append(getPointerString(object));
        } else {
            result.append(NULL_OBJECT_STRING);
        }
        return new String(result);
    }

    /**
     * Returns a unique descriptor string that includes the object's class' base name and a unique
     * integer identifier.
     *
     * @param object the Object for which a unique descriptor string is desired.
     * @return the unique descriptor String for the object, NOT fully-qualified.
     */
    public static String getUniqueDescriptor(Object object) {
        return getUniqueDescriptor(object, false);
    }

    /**
     * Returns the parameter types of the given method.
     *
     * @param method the Method whose parameter types are being queried.
     * @return the array of Class elements representing m's parameters.  May be null if m does not utilize parameters.
     */
    public static Class<?>[] getParameterTypes(Method method) throws CacheException {
        return cache.getMethodParameterTypes(method);
    }

    /**
     * Finds the appropriate parameter types for the given {@link Method} and
     * {@link Class} instance of the type the method is associated with.  Correctly
     * finds generic types if running in &gt;= 1.5 jre as well.
     *
     * @param type   The class type the method is being executed against.
     * @param method The method to find types for.
     * @return Array of parameter types for the given method.
     */
    public static Class<?>[] findParameterTypes(Class<?> type, Method method) {
        if (type == null || type.getGenericSuperclass() == null || !(type.getGenericSuperclass() instanceof ParameterizedType)) {
            return getParameterTypes(method);
        }

        GenericMethodParameterTypeCacheEntry key = new GenericMethodParameterTypeCacheEntry(method, type);
        return cache.getGenericMethodParameterTypes(key);
    }

    /**
     * Returns the parameter types of the given method.
     *
     * @param constructor the Constructor whose parameter types are being queried.
     * @return the array of Class elements representing c's parameters.  May be null if c does not utilize parameters.
     */
    public static Class<?>[] getParameterTypes(Constructor<?> constructor) throws CacheException {
        return cache.getParameterTypes(constructor);
    }

    /**
     * Gets the SecurityManager that OGNL uses to determine permissions for invoking methods.
     *
     * @return SecurityManager for OGNL
     * @deprecated will be removed in 3.5.x
     */
    @Deprecated
    public static SecurityManager getSecurityManager() {
        return securityManager;
    }

    /**
     * Sets the SecurityManager that OGNL uses to determine permissions for invoking methods.
     *
     * @param value SecurityManager to set
     * @deprecated will be removed in 3.5.x
     */
    @Deprecated
    public static void setSecurityManager(SecurityManager value) {
        securityManager = value;
    }

    /**
     * Permission will be named "invoke.&lt;declaring-class&gt;.&lt;method-name&gt;".
     *
     * @param method the Method whose Permission is being requested.
     * @return the Permission for method named "invoke.&lt;declaring-class&gt;.&lt;method-name&gt;".
     * @deprecated since 3.4.6, forRemoval = true
     */
    @Deprecated
    public static Permission getPermission(Method method) throws CacheException {
        PermissionCacheEntry key = new PermissionCacheEntry(method);
        return cache.getInvokePermission(key);
    }

    /**
     * Shared by {@link #invokeMethod} and the expression compiler so both modes refuse the same methods.
     */
    static boolean isBlockedByStricterInvocation(Method method) {
        if (!_useStricterInvocation) {
            return false;
        }
        return (AO_SETACCESSIBLE_REF != null && AO_SETACCESSIBLE_REF.equals(method)) ||
                (AO_SETACCESSIBLE_ARR_REF != null && AO_SETACCESSIBLE_ARR_REF.equals(method)) ||
                (SYS_EXIT_REF != null && SYS_EXIT_REF.equals(method)) ||
                (SYS_CONSOLE_REF != null && SYS_CONSOLE_REF.equals(method)) ||
                BLOCKED_DECLARING_CLASS.get(method.getDeclaringClass());
    }

    private static final ClassValue<Boolean> BLOCKED_DECLARING_CLASS = new ClassValue<Boolean>() {
        @Override
        protected Boolean computeValue(Class<?> declaringClass) {
            return AccessibleObjectHandler.class.isAssignableFrom(declaringClass) ||
                    ClassResolver.class.isAssignableFrom(declaringClass) ||
                    MethodAccessor.class.isAssignableFrom(declaringClass) ||
                    MemberAccess.class.isAssignableFrom(declaringClass) ||
                    OgnlContext.class.isAssignableFrom(declaringClass) ||
                    Runtime.class.isAssignableFrom(declaringClass) ||
                    ClassLoader.class.isAssignableFrom(declaringClass) ||
                    ProcessBuilder.class.isAssignableFrom(declaringClass) ||
                    Method.class.isAssignableFrom(declaringClass) ||
                    Constructor.class.isAssignableFrom(declaringClass) ||
                    Field.class.isAssignableFrom(declaringClass) ||
                    AccessibleObjectHandlerJDK9Plus.unsafeOrDescendant(declaringClass);
        }
    };

    public static Object invokeMethod(Object target, Method method, Object[] argsArray)
            throws InvocationTargetException, IllegalAccessException {
        boolean syncInvoke;
        boolean checkPermission;
        Boolean methodAccessCacheValue;
        Boolean methodPermCacheValue;

        if (isBlockedByStricterInvocation(method)) {
            throw new IllegalAccessException("Method [" + method + "] cannot be called from within OGNL invokeMethod() " +
                    "under stricter invocation mode.");
        }

        // only synchronize method invocation if it actually requires it
        // double null check to avoid synchronizing on the method when cache is already populated

        methodAccessCacheValue = cache.getMethodNeedsAccess(method);
        if (methodAccessCacheValue == null) {
            synchronized (method) {
                methodAccessCacheValue = cache.getMethodNeedsAccess(method);
                if (methodAccessCacheValue == null) {
                    if (!Modifier.isPublic(method.getModifiers()) || !Modifier.isPublic(method.getDeclaringClass().getModifiers())) {
                        if (!(method.isAccessible())) {
                            methodAccessCacheValue = Boolean.TRUE;
                        } else {
                            methodAccessCacheValue = Boolean.FALSE;
                        }
                    } else {
                        methodAccessCacheValue = Boolean.FALSE;
                    }
                    cache.putMethodNeedsAccess(method, methodAccessCacheValue);
                }
            }
        }
        syncInvoke = Boolean.TRUE.equals(methodAccessCacheValue);

        methodPermCacheValue = cache.getMethodPermitted(method);
        if (methodPermCacheValue == null) {
            synchronized (method) {
                methodPermCacheValue = cache.getMethodPermitted(method);
                if (methodPermCacheValue == null) {
                    if (securityManager != null) {
                        try {
                            securityManager.checkPermission(getPermission(method));
                            methodPermCacheValue = Boolean.TRUE;
                            cache.putMethodPermitted(method, methodPermCacheValue);
                        } catch (SecurityException ex) {
                            methodPermCacheValue = Boolean.FALSE;
                            cache.putMethodPermitted(method, methodPermCacheValue);
                            throw new IllegalAccessException("Method [" + method + "] cannot be accessed.");
                        }
                    } else {
                        methodPermCacheValue = Boolean.TRUE;
                        cache.putMethodPermitted(method, methodPermCacheValue);
                    }
                }
            }
        }
        checkPermission = Boolean.FALSE.equals(methodPermCacheValue);

        Object result;

        if (syncInvoke) //if is not public and is not accessible
        {
            synchronized (method) {
                if (checkPermission) {
                    try {
                        securityManager.checkPermission(getPermission(method));
                    } catch (SecurityException ex) {
                        throw new IllegalAccessException("Method [" + method + "] cannot be accessed.");
                    }
                }

                _accessibleObjectHandler.setAccessible(method, true);
                try {
                    result = invokeMethodInsideSandbox(target, method, argsArray);
                } finally {
                    _accessibleObjectHandler.setAccessible(method, false);
                }
            }
        } else {
            if (checkPermission) {
                try {
                    securityManager.checkPermission(getPermission(method));
                } catch (SecurityException ex) {
                    throw new IllegalAccessException("Method [" + method + "] cannot be accessed.");
                }
            }

            result = invokeMethodInsideSandbox(target, method, argsArray);
        }

        return result;
    }

    private static Object invokeMethodInsideSandbox(Object target, Method method, Object[] argsArray)
            throws InvocationTargetException, IllegalAccessException {

        if (_disableOgnlSecurityManagerOnInit) {
            return method.invoke(target, argsArray);  // Feature was disabled at OGNL initialization.
        }

        try {
            if (System.getProperty(OGNL_SECURITY_MANAGER) == null) {
                return method.invoke(target, argsArray);
            }
        } catch (SecurityException ignored) {
            // already enabled or user has applied a policy that doesn't allow read property so we have to honor user's sandbox
        }

        if (ClassLoader.class.isAssignableFrom(method.getDeclaringClass())) {
            // to support OgnlSecurityManager.isAccessDenied
            throw new IllegalAccessException("OGNL direct access to class loader denied!");
        }

        // creating object before entering sandbox to load classes out of the sandbox
        UserMethod userMethod = new UserMethod(target, method, argsArray);
        Permissions p = new Permissions(); // not any permission
        ProtectionDomain pd = new ProtectionDomain(null, p);
        AccessControlContext acc = new AccessControlContext(new ProtectionDomain[]{pd});

        Object ognlSecurityManager = OgnlSecurityManagerFactory.getOgnlSecurityManager();

        Long token;
        try {
            token = (Long) ognlSecurityManager.getClass().getMethod("enter").invoke(ognlSecurityManager);
        } catch (NoSuchMethodException e) {
            throw new InvocationTargetException(e);
        }
        if (token == null) {
            // user has applied a policy that doesn't allow setSecurityManager so we have to honor user's sandbox
            return method.invoke(target, argsArray);
        }

        // execute user method body with all permissions denied
        try {
            return AccessController.doPrivileged(userMethod, acc);
        } catch (PrivilegedActionException e) {
            if (e.getException() instanceof InvocationTargetException) {
                throw (InvocationTargetException) e.getException();
            }
            throw new InvocationTargetException(e);
        } finally {
            try {
                ognlSecurityManager.getClass().getMethod("leave", long.class).invoke(ognlSecurityManager, token);
            } catch (NoSuchMethodException e) {
                throw new InvocationTargetException(e);
            }
        }
    }

    /**
     * Gets the class for a method argument that is appropriate for looking up methods by
     * reflection, by looking for the standard primitive wrapper classes and exchanging for them
     * their underlying primitive class objects. Other classes are passed through unchanged.
     *
     * @param arg an object that is being passed to a method
     * @return the class to use to look up the method
     */
    public static Class<?> getArgClass(Object arg) {
        if (arg == null)
            return null;
        Class<?> c = arg.getClass();
        if (c == Boolean.class)
            return Boolean.TYPE;
        else if (c.getSuperclass() == Number.class) {
            if (c == Integer.class)
                return Integer.TYPE;
            if (c == Double.class)
                return Double.TYPE;
            if (c == Byte.class)
                return Byte.TYPE;
            if (c == Long.class)
                return Long.TYPE;
            if (c == Float.class)
                return Float.TYPE;
            if (c == Short.class)
                return Short.TYPE;
        } else if (c == Character.class)
            return Character.TYPE;
        return c;
    }

    public static Class<?>[] getArgClasses(Object[] args) {
        if (args == null) return null;

        Class<?>[] argClasses = new Class[args.length];
        for (int i = 0; i < args.length; i++) {
            argClasses[i] = getArgClass(args[i]);
        }
        return argClasses;
    }

    /**
     * Tells whether the given object is compatible with the given class ---that is, whether the
     * given object can be passed as an argument to a method or constructor whose parameter type is
     * the given class. If object is null this will return true because null is compatible with any
     * type.
     *
     * @param object the Object to check for type-compatibility with Class c.
     * @param c      the Class for which object's type-compatibility is being checked.
     * @return true if object is type-compatible with c.
     */
    public static boolean isTypeCompatible(Object object, Class<?> c) {
        if (object == null)
            return true;

        ArgsCompatbilityReport report = new ArgsCompatbilityReport(0, new boolean[1]);
        if (!isTypeCompatible(getArgClass(object), c, 0, report))
            return false;

        return !report.conversionNeeded[0]; // we don't allow conversions during this path...
    }

    public static boolean isTypeCompatible(Class<?> parameterClass, Class<?> methodArgumentClass, int index, ArgsCompatbilityReport report) {
        if (parameterClass == null) {
            // happens when we cannot determine parameter...
            report.score += 500;
            return true;
        }
        if (parameterClass == methodArgumentClass)
            return true;  // exact match, no additional score
        //if (methodArgumentClass.isPrimitive())
        //    return false; // really? int can be assigned to long... *hmm*
        if (methodArgumentClass.isArray()) {
            if (parameterClass.isArray()) {
                Class<?> pct = parameterClass.getComponentType();
                Class<?> mct = methodArgumentClass.getComponentType();
                if (mct.isAssignableFrom(pct)) {
                    // two arrays are better then a array and a list or other conversions...
                    report.score += 25;
                    return true;
                }
                //return isTypeCompatible(pct, mct, index, report); // check inner classes
            }
            if (Collection.class.isAssignableFrom(parameterClass)) {
                // we have to assume that all Collections carry objects - generics access is of no use during runtime because of
                // Type Erasure - http://www.angelikalanger.com/GenericsFAQ/FAQSections/TechnicalDetails.html#Type%20Erasure
                Class<?> mct = methodArgumentClass.getComponentType();
                if (mct == Object.class) {
                    report.conversionNeeded[index] = true;
                    report.score += 30;
                    return true;
                } else {
                    // Okay, the items from the list *might* not match. we better don't do that...
                    return false;
                }
            }
        } else if (Collection.class.isAssignableFrom(methodArgumentClass)) {
            if (parameterClass.isArray()) {
                // TODO get generics type here and do further evaluations...
                report.conversionNeeded[index] = true;
                report.score += 50;
                return true;
            }
            if (Collection.class.isAssignableFrom(parameterClass)) {
                if (methodArgumentClass.isAssignableFrom(parameterClass)) {
                    // direct possible List assignment - good match...
                    report.score += 2;
                    return true;
                }
                // TODO get generics type here and do further evaluations...
                report.conversionNeeded[index] = true;
                report.score += 50;
                return true;
            }
        }
        if (methodArgumentClass.isAssignableFrom(parameterClass)) {
            report.score += 40;  // works but might not the best match - weight of 50..
            return true;
        }
        if (parameterClass.isPrimitive()) {
            Class<?> ptc = primitiveWrapperClasses.get(parameterClass);
            if (methodArgumentClass == ptc) {
                report.score += 2;   // quite an good match
                return true;
            }
            if (methodArgumentClass.isAssignableFrom(ptc)) {
                report.score += 10;  // works but might not the best match - weight of 10..
                return true;
            }
        }
        return false;  // dosn't match.
        /*
        boolean result = true;

        if (parameterClass != null) {
            if (methodArgumentClass.isPrimitive()) {
                if (parameterClass != methodArgumentClass) {
                    result = false;
                }
            } else if (!methodArgumentClass.isAssignableFrom(parameterClass)) {
                result = false;
            }
        }
        return result;
        */
    }

    /**
     * Tells whether the given array of objects is compatible with the given array of classes---that
     * is, whether the given array of objects can be passed as arguments to a method or constructor
     * whose parameter types are the given array of classes.
     */
    public static class ArgsCompatbilityReport {
        int score;
        boolean[] conversionNeeded;

        public ArgsCompatbilityReport(int score, boolean[] conversionNeeded) {
            this.score = score;
            this.conversionNeeded = conversionNeeded;
        }
    }

    public static final ArgsCompatbilityReport NoArgsReport = new ArgsCompatbilityReport(0, new boolean[0]);

    public static boolean areArgsCompatible(Object[] args, Class<?>[] classes) {
        ArgsCompatbilityReport report = areArgsCompatible(getArgClasses(args), classes, null);
        if (report == null)
            return false;
        for (boolean conversionNeeded : report.conversionNeeded)
            if (conversionNeeded)
                return false;
        return true;
    }

    public static ArgsCompatbilityReport areArgsCompatible(Class<?>[] args, Class<?>[] classes, Method m) {
        boolean varArgs = m != null && m.isVarArgs();

        if (args == null || args.length == 0) {    // handle methods without arguments
            if (classes == null || classes.length == 0) {
                return NoArgsReport;
            } else {
                if (varArgs) {
                    return NoArgsReport;
                }
                return null;
            }
        }
        if (args.length != classes.length && !varArgs) {
            return null;
        } else if (varArgs) {
            /*
             *  varArg's start with a penalty of 1000.
             *  There are some java compiler rules that are hopefully reflectet by this penalty:
             *  * Legacy beats Varargs
             *  * Widening beats Varargs
             *  * Boxing beats Varargs
             */
            ArgsCompatbilityReport report = new ArgsCompatbilityReport(1000, new boolean[args.length]);
            /*
             *  varargs signature is: method(type1, type2, typeN, typeV ...)
             *  This means: All arguments up to typeN needs exact matching, all varargs need to match typeV
             */
            if (classes.length - 1 > args.length)
                // we don't have enough arguments to provide the required 'fixed' arguments
                return null;

            // type check on fixed arguments
            for (int index = 0, count = classes.length - 1; index < count; ++index)
                if (!isTypeCompatible(args[index], classes[index], index, report))
                    return null;

            // type check on varargs
            Class<?> varArgsType = classes[classes.length - 1].getComponentType();
            for (int index = classes.length - 1, count = args.length; index < count; ++index)
                if (!isTypeCompatible(args[index], varArgsType, index, report))
                    return null;

            return report;
        } else {
            ArgsCompatbilityReport report = new ArgsCompatbilityReport(0, new boolean[args.length]);
            for (int index = 0, count = args.length; index < count; ++index)
                if (!isTypeCompatible(args[index], classes[index], index, report))
                    return null;
            return report;
        }
    }

    /**
     * Checks if a class is likely to be accessible, considering the Java module system.
     * This helps avoid selecting methods from internal JDK classes that are not exported.
     * <p>
     * Package-private for testing purposes.
     *
     * @param clazz the class to check
     * @return true if the class is likely accessible, false if it's likely inaccessible
     */
    static boolean isLikelyAccessible(Class<?> clazz) {
        // Interfaces are generally preferred as they represent the public contract
        if (clazz.isInterface()) {
            return true;
        }

        // Java 8 compatible: getPackageName() doesn't exist in Java 8
        String packageName = clazz.getPackage() != null ? clazz.getPackage().getName() : "";

        // Empty package name (default package) - treat as accessible
        if (packageName == null || packageName.isEmpty()) {
            return true;
        }

        // Check for known internal/unexported packages
        // On Java 8, we rely solely on package name heuristics above
        // This is sufficient as the main issues are with well-known internal packages
        return !packageName.startsWith("sun.") &&
                !packageName.startsWith("com.sun.") &&
                !packageName.startsWith("jdk.internal.") &&
                !packageName.startsWith("java.awt.peer") &&
                !packageName.startsWith("java.dyn") &&
                !packageName.startsWith("org.jcp.xml.dsig.internal");
    }

    /**
     * Tells whether the first array of classes is more specific than the second. Assumes that the
     * two arrays are of the same length.
     *
     * @param classes1 the Class array being checked to see if it is "more specific" than classes2.
     * @param classes2 the Class array that classes1 is being checked against to see if classes1 is "more specific" than classes2.
     * @return true if the classes1 Class contents are "more specific" than classes2 Class contents, false otherwise.
     */
    public static boolean isMoreSpecific(Class<?>[] classes1, Class<?>[] classes2) {
        for (int index = 0, count = classes1.length; index < count; ++index) {
            Class<?> c1 = classes1[index], c2 = classes2[index];
            if (c1 == c2)
                continue;
            else if (c1.isPrimitive())
                return true;
            else if (c1.isAssignableFrom(c2))
                return false;
            else if (c2.isAssignableFrom(c1))
                return true;
        }

        // They are the same! So the first is not more specific than the second.
        return false;
    }

    public static String getModifierString(int modifiers) {
        String result;

        if (Modifier.isPublic(modifiers))
            result = "public";
        else if (Modifier.isProtected(modifiers))
            result = "protected";
        else if (Modifier.isPrivate(modifiers))
            result = "private";
        else
            result = "";
        if (Modifier.isStatic(modifiers))
            result = "static " + result;
        if (Modifier.isFinal(modifiers))
            result = "final " + result;
        if (Modifier.isNative(modifiers))
            result = "native " + result;
        if (Modifier.isSynchronized(modifiers))
            result = "synchronized " + result;
        if (Modifier.isTransient(modifiers))
            result = "transient " + result;
        return result;
    }

    public static <T> Class<T> classForName(OgnlContext context, String className) throws ClassNotFoundException {
        Class<?> result = primitiveTypes.get(className);

        if (result == null) {
            ClassResolver resolver;

            if ((context == null) || ((resolver = context.getClassResolver()) == null)) {
                resolver = new DefaultClassResolver();
            }
            result = resolver.<T>classForName(className, context);
        }

        if (result == null)
            throw new ClassNotFoundException("Unable to resolve class: " + className);

        return (Class<T>) result;
    }

    public static boolean isInstance(OgnlContext context, Object value, String className)
            throws OgnlException {
        try {
            Class<?> c = classForName(context, className);
            return c.isInstance(value);
        } catch (ClassNotFoundException e) {
            throw new OgnlException("No such class: " + className, e);
        }
    }

    public static Object getPrimitiveDefaultValue(Class<?> forClass) {
        return primitiveDefaults.get(forClass);
    }

    public static Object getNumericDefaultValue(Class<?> forClass) {
        return numericDefaults.get(forClass);
    }

    public static Object getConvertedType(OgnlContext context, Object target, Member member, String propertyName,
                                          Object value, Class<?> type) {
        return context.getTypeConverter().convertValue(context, target, member, propertyName, value, type);
    }

    public static boolean getConvertedTypes(OgnlContext context, Object target, Member member, String propertyName,
                                            Class<?>[] parameterTypes, Object[] args, Object[] newArgs) {
        boolean result = false;

        if (parameterTypes.length == args.length) {
            result = true;
            for (int i = 0, ilast = parameterTypes.length - 1; result && (i <= ilast); i++) {
                Object arg = args[i];
                Class<?> type = parameterTypes[i];

                if (isTypeCompatible(arg, type)) {
                    newArgs[i] = arg;
                } else {
                    Object v = getConvertedType(context, target, member, propertyName, arg, type);

                    if (v == OgnlRuntime.NoConversionPossible) {
                        result = false;
                    } else {
                        newArgs[i] = v;
                    }
                }
            }
        }
        return result;
    }

    public static Constructor<?> getConvertedConstructorAndArgs(OgnlContext context, Object target, List<Constructor<?>> constructors,
                                                                Object[] args, Object[] newArgs) {
        Constructor<?> result = null;
        TypeConverter converter = context.getTypeConverter();

        if ((converter != null) && (constructors != null)) {
            for (int i = 0, icount = constructors.size(); (result == null) && (i < icount); i++) {
                Constructor<?> ctor = constructors.get(i);
                Class<?>[] parameterTypes = getParameterTypes(ctor);

                if (getConvertedTypes(context, target, ctor, null, parameterTypes, args, newArgs)) {
                    result = ctor;
                }
            }
        }
        return result;
    }

    /**
     * Gets the appropriate method to be called for the given target, method name and arguments. If
     * successful this method will return the Method within the target that can be called and the
     * converted arguments in actualArgs. If unsuccessful this method will return null and the
     * actualArgs will be empty.
     *
     * @param context      The current execution context.
     * @param source       Target object to run against or method name.
     * @param target       Instance of object to be run against.
     * @param propertyName Name of property to get method of.
     * @param methodName   Name of the method to get from known methods.
     * @param methods      List of current known methods.
     * @param args         Arguments originally passed in.
     * @param actualArgs   Converted arguments.
     * @return Best method match or null if none could be found.
     */
    public static Method getAppropriateMethod(OgnlContext context, Object source, Object target, String propertyName,
                                              String methodName, List<Method> methods, Object[] args, Object[] actualArgs) {
        Method result = null;

        if (methods != null) {
            Class<?> typeClass = target != null ? target.getClass() : null;
            if (typeClass == null && source instanceof Class) {
                typeClass = (Class<?>) source;
            }
            Class<?>[] argClasses = getArgClasses(args);

            MatchingMethod mm = resolveBestMethod(methods, typeClass, methodName, argClasses);
            if (mm != null) {
                result = mm.mMethod;
                Class<?>[] mParameterTypes = mm.mParameterTypes;
                System.arraycopy(args, 0, actualArgs, 0, args.length);

                if (actualArgs.length > 0) {
                    for (int j = 0; j < mParameterTypes.length; j++) {
                        Class<?> type = mParameterTypes[j];

                        if (mm.report.conversionNeeded[j] || (type.isPrimitive() && (actualArgs[j] == null))) {
                            actualArgs[j] = getConvertedType(context, source, result, propertyName, args[j], type);
                        }
                    }
                }
            }
        }

        if (result == null) {
            result = getConvertedMethodAndArgs(context, target, propertyName, methods, args, actualArgs);
        }

        return result;
    }

    public static Method getConvertedMethodAndArgs(OgnlContext context, Object target, String propertyName,
                                                   List<Method> methods, Object[] args, Object[] newArgs) {
        Method result = null;
        TypeConverter converter = context.getTypeConverter();

        if ((converter != null) && (methods != null)) {
            for (int i = 0, icount = methods.size(); (result == null) && (i < icount); i++) {
                Method m = methods.get(i);
                Class<?>[] parameterTypes = findParameterTypes(target != null ? target.getClass() : null, m);//getParameterTypes(m);

                if (getConvertedTypes(context, target, m, propertyName, parameterTypes, args, newArgs)) {
                    result = m;
                }
            }
        }
        return result;
    }

    /**
     * Stored instead of the chosen method when none of the methods matched.
     */
    private static final MatchingMethod NO_MATCHING_METHOD = new MatchingMethod(null, 0, null, null);

    /**
     * What the choice made by {@link #findBestMethod(List, Class, String, Class[])} depends on, besides the
     * methods themselves. A null argument has no class, so its entry in {@code argClasses} is null.
     */
    private static final class MethodResolutionKey {

        private final Class<?> typeClass;
        private final String name;
        private final Class<?>[] argClasses;
        private final int hash;

        MethodResolutionKey(Class<?> typeClass, String name, Class<?>[] argClasses) {
            this.typeClass = typeClass;
            this.name = name;
            this.argClasses = argClasses;
            this.hash = 31 * (31 * Objects.hashCode(typeClass) + Objects.hashCode(name)) + Arrays.hashCode(argClasses);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof MethodResolutionKey)) {
                return false;
            }
            MethodResolutionKey other = (MethodResolutionKey) o;
            return typeClass == other.typeClass
                    && Objects.equals(name, other.name)
                    && Arrays.equals(argClasses, other.argClasses);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }

    private static class MatchingMethod implements MethodList.Resolution {

        Method mMethod;
        int score;
        ArgsCompatbilityReport report;
        Class<?>[] mParameterTypes;

        private MatchingMethod(Method method, int score, ArgsCompatbilityReport report, Class<?>[] mParameterTypes) {
            this.mMethod = method;
            this.score = score;
            this.report = report;
            this.mParameterTypes = mParameterTypes;
        }
    }

    /**
     * Same as {@link #findBestMethod(List, Class, String, Class[], boolean[])}, but for the method lists of the
     * method cache it remembers the outcome per type, name and argument types, so that calling the same method
     * again with arguments of the same types does not go through all the candidates again.
     * <p>
     * Only the choice of method is remembered. Whether the method may be called is still checked on every call.
     */
    private static MatchingMethod resolveBestMethod(List<Method> methods, Class<?> typeClass, String name, Class<?>[] argClasses) {
        if (!(methods instanceof MethodList)) {
            return findBestMethod(methods, typeClass, name, argClasses);
        }

        // The resolutions belong to the methods the list holds right now. The choice is made from that same
        // content and stored with it, so a list changed in the meantime never gets an outdated choice.
        Class<?> owner = ((MethodList) methods).owner();
        MethodList.Resolutions resolutions = ((MethodList) methods).resolutions();
        MethodResolutionKey key = new MethodResolutionKey(typeClass, name, argClasses);
        MethodList.Resolution resolution = resolutions.get(key);
        if (resolution instanceof MatchingMethod) {
            return resolution == NO_MATCHING_METHOD ? null : (MatchingMethod) resolution;
        }

        boolean[] ambiguityReported = new boolean[1];
        MatchingMethod mm = findBestMethod(resolutions.methods(), typeClass, name, argClasses, ambiguityReported);
        // A choice that was reported as ambiguous keeps being resolved (and reported) on every call
        if (!ambiguityReported[0] && canRememberIn(owner, typeClass, argClasses)) {
            resolutions.put(key, mm == null ? NO_MATCHING_METHOD : mm);
        }
        return mm;
    }

    /**
     * Remembering a resolution keeps {@code typeClass} and the argument classes reachable from the method list of
     * {@code owner}, so it is only done when they cannot outlive it, e.g. not a webapp class passed to a JDK method.
     */
    static boolean canRememberIn(Class<?> owner, Class<?> typeClass, Class<?>[] argClasses) {
        if (typeClass == null) {
            return false;
        }
        try {
            ClassLoader ownerLoader = owner.getClassLoader();
            if (!isSameOrAncestor(typeClass.getClassLoader(), ownerLoader)) {
                return false;
            }
            for (Class<?> argClass : argClasses) {
                if (argClass != null && !isSameOrAncestor(argClass.getClassLoader(), ownerLoader)) {
                    return false;
                }
            }
            return true;
        } catch (SecurityException e) {
            // without access to the class loaders the answer is unknown, so nothing gets remembered
            return false;
        }
    }

    private static boolean isSameOrAncestor(ClassLoader candidate, ClassLoader loader) {
        if (candidate == null) {
            return true;
        }
        for (ClassLoader current = loader; current != null; current = current.getParent()) {
            if (current == candidate) {
                return true;
            }
        }
        return false;
    }

    private static MatchingMethod findBestMethod(List<Method> methods, Class<?> typeClass, String name, Class<?>[] argClasses) {
        return findBestMethod(methods, typeClass, name, argClasses, null);
    }

    /**
     * @param ambiguityReported if not null, its first element is set when two methods could not be told apart
     *                          and that was written to {@code System.err}.
     */
    private static MatchingMethod findBestMethod(List<Method> methods, Class<?> typeClass, String name, Class<?>[] argClasses,
                                                 boolean[] ambiguityReported) {
        MatchingMethod mm = null;
        IllegalArgumentException failure = null;
        for (Method method : methods) {
            Class<?>[] mParameterTypes = findParameterTypes(typeClass, method);
            ArgsCompatbilityReport report = areArgsCompatible(argClasses, mParameterTypes, method);
            if (report == null)
                continue;

            String methodName = method.getName();
            int score = report.score;
            if (name.equals(methodName)) {
                // exact match - no additinal score...
            } else if (name.equalsIgnoreCase(methodName)) {
                // minimal penalty..
                score += 200;
            } else if (methodName.toLowerCase().endsWith(name.toLowerCase())) {
                // has a prefix...
                score += 500;
            } else {
                // just in case...
                score += 5000;
            }
            if (mm == null || mm.score > score) {
                mm = new MatchingMethod(method, score, report, mParameterTypes);
                failure = null;
            } else if (mm.score == score) {
                // it happens that we see the same method signature multiple times - for the current class or interfaces ...
                // check for same signature
                if (Arrays.equals(mm.mMethod.getParameterTypes(), method.getParameterTypes()) && mm.mMethod.getName().equals(method.getName())) {
                    // it is the same method. Prefer accessible ones over inaccessible ones
                    Class<?> currentClass = mm.mMethod.getDeclaringClass();
                    Class<?> newClass = method.getDeclaringClass();

                    boolean currentAccessible = isLikelyAccessible(currentClass);
                    boolean newAccessible = isLikelyAccessible(newClass);

                    // Primary goal: prefer accessible methods over inaccessible ones (fixes issue #286)
                    if (!currentAccessible && newAccessible) {
                        mm = new MatchingMethod(method, score, report, mParameterTypes);
                        failure = null;
                    } else if (currentAccessible && !newAccessible) {
                        // Current is accessible, new is not - keep current (no change needed)
                    } else {
                        // Both accessible or both inaccessible - use original tie-breaking logic
                        // Prefer public classes
                        if (!Modifier.isPublic(currentClass.getModifiers())
                                && Modifier.isPublic(newClass.getModifiers())) {
                            mm = new MatchingMethod(method, score, report, mParameterTypes);
                            failure = null;
                        }
                    }
                } else {
                    // two methods with same score - direct compare to find the better one...
                    // legacy wins over varargs
                    if (method.isVarArgs() || mm.mMethod.isVarArgs()) {
                        if (method.isVarArgs() && !mm.mMethod.isVarArgs()) {
                            // keep with current
                        } else if (!method.isVarArgs()) {
                            // legacy wins...
                            mm = new MatchingMethod(method, score, report, mParameterTypes);
                            failure = null;
                        } else {
                            // both arguments are varargs...
                            System.err.println("Two vararg methods with same score(" + score + "): \"" + mm.mMethod + "\" and \"" + method + "\" please report!");
                            if (ambiguityReported != null) {
                                ambiguityReported[0] = true;
                            }
                        }
                    } else {
                        int scoreCurr = 0;
                        int scoreOther = 0;
                        for (int j = 0; j < argClasses.length; j++) {
                            Class<?> argClass = argClasses[j];
                            Class<?> mcClass = mm.mParameterTypes[j];
                            Class<?> moClass = mParameterTypes[j];
                            if (argClass == null) {    // TODO can we avoid this case?
                                // we don't know the class. use the most generic implementation...
                                if (mcClass == moClass) {
                                    // equal args - no winner...
                                } else if (mcClass.isAssignableFrom(moClass)) {
                                    scoreOther += 1000;    // current wins...
                                } else if (moClass.isAssignableFrom(moClass)) {
                                    scoreCurr += 1000;    // other wins...
                                } else {
                                    // both items can't be assigned to each other..
                                    failure = new IllegalArgumentException("Can't decide wich method to use: \"" + mm.mMethod + "\" or \"" + method + "\"");
                                }
                            } else {
                                // we try to find the more specific implementation
                                if (mcClass == moClass) {
                                    // equal args - no winner...
                                } else if (mcClass == argClass) {
                                    scoreOther += 100;    // current wins...
                                } else if (moClass == argClass) {
                                    scoreCurr += 100;    // other wins...
                                } else if (mcClass.isAssignableFrom(moClass)) {
                                    scoreOther += 50;    // current wins...
                                } else if (moClass.isAssignableFrom(moClass)) {
                                    scoreCurr += 50;    // other wins...
                                } else {
                                    // both items can't be assigned to each other..
                                    // TODO: if this happens we have to put some weight on the inheritance...
                                    failure = new IllegalArgumentException("Can't decide wich method to use: \"" + mm.mMethod + "\" or \"" + method + "\"");
                                }
                            }
                        }
                        if (scoreCurr == scoreOther) {
                            if (failure == null) {
                                boolean currentIsAbstract = Modifier.isAbstract(mm.mMethod.getModifiers());
                                boolean otherIsAbstract = Modifier.isAbstract(method.getModifiers());
                                if (currentIsAbstract == otherIsAbstract) {
                                    // Only report as an error when the score is equal and BOTH methods are abstract or BOTH are concrete.
                                    // If one is abstract and the other concrete then either choice should work for OGNL,
                                    // so we just keep the current choice and continue (without error output).
                                    System.err.println("Two methods with same score(" + score + "): \"" + mm.mMethod + "\" and \"" + method + "\" please report!");
                                    if (ambiguityReported != null) {
                                        ambiguityReported[0] = true;
                                    }
                                }
                            }
                        } else if (scoreCurr > scoreOther) {
                            // other wins...
                            mm = new MatchingMethod(method, score, report, mParameterTypes);
                            failure = null;
                        } // else current one wins...
                    }
                }
            }
        }
        if (failure != null)
            throw failure;
        return mm;
    }

    public static Object callAppropriateMethod(OgnlContext context, Object source, Object target, String methodName,
                                               String propertyName, List<Method> methods, Object[] args)
            throws MethodFailedException {
        Throwable reason;
        Object[] actualArgs = new Object[args.length];

        try {
            Method method = getAppropriateMethod(context, source, target, propertyName, methodName, methods, args, actualArgs);

            if (!isMethodAccessible(context, source, method, propertyName)) {
                StringBuilder buffer = new StringBuilder();
                String className = "";

                if (target != null) {
                    className = target.getClass().getName() + ".";
                }

                for (int i = 0, ilast = args.length - 1; i <= ilast; i++) {
                    Object arg = args[i];

                    buffer.append((arg == null) ? NULL_STRING : arg.getClass().getName());
                    if (i < ilast) {
                        buffer.append(", ");
                    }
                }

                throw new NoSuchMethodException(className + methodName + "(" + buffer + ")");
            }

            Object[] convertedArgs = actualArgs;

            if (method.isVarArgs()) {
                Class<?>[] parmTypes = method.getParameterTypes();

                // split arguments in to two dimensional array for varargs reflection invocation
                // where it is expected that the parameter passed in to invoke the method
                // will look like "new Object[] { arrayOfNonVarArgsArguments, arrayOfVarArgsArguments }"

                for (int i = 0; i < parmTypes.length; i++) {
                    if (parmTypes[i].isArray()) {
                        convertedArgs = new Object[i + 1];
                        if (actualArgs.length > 0) {
                            System.arraycopy(actualArgs, 0, convertedArgs, 0, convertedArgs.length);
                        }

                        Object[] varArgs;

                        // if they passed in varargs arguments grab them and dump in to new varargs array

                        if (actualArgs.length > i) {
                            List<Object> varArgsList = new ArrayList<>();
                            for (int j = i; j < actualArgs.length; j++) {
                                if (actualArgs[j] != null) {
                                    varArgsList.add(actualArgs[j]);
                                }
                            }

                            if (actualArgs.length == 1) {
                                varArgs = (Object[]) Array.newInstance(args[0].getClass(), 1);
                            } else {
                                varArgs = (Object[]) Array.newInstance(parmTypes[i].getComponentType(), varArgsList.size());
                            }
                            System.arraycopy(varArgsList.toArray(), 0, varArgs, 0, varArgs.length);
                        } else {
                            varArgs = new Object[0];
                        }
                        // If this is the only parameter, explode the array
                        if (actualArgs.length == 1 && args[0].getClass().isArray()) {
                            convertedArgs = varArgs;
                        } else { // there are more parameters, varargs is the last one
                            convertedArgs[i] = varArgs;
                        }
                        break;
                    }
                }
            }

            return invokeMethod(target, method, convertedArgs);

        } catch (NoSuchMethodException | IllegalAccessException e) {
            reason = e;
        } catch (InvocationTargetException e) {
            reason = e.getTargetException();
        }

        throw new MethodFailedException(source, methodName, reason);
    }

    public static Object callStaticMethod(OgnlContext context, String className, String methodName, Object[] args)
            throws OgnlException {
        try {
            Class<?> targetClass = classForName(context, className);

            MethodAccessor ma = getMethodAccessor(targetClass);

            return ma.callStaticMethod(context, targetClass, methodName, args);
        } catch (ClassNotFoundException ex) {
            throw new MethodFailedException(className, methodName, ex);
        }
    }

    /**
     * Invokes the specified method against the target object.
     *
     * @param context      The current execution context.
     * @param target       The object to invoke the method on.
     * @param methodName   Name of the method - as in "getValue" or "add", etc..
     * @param propertyName Name of the property to call instead?
     * @param args         Optional arguments needed for method.
     * @return Result of invoking method.
     * @throws OgnlException For lots of different reasons.
     * @deprecated Use {@link #callMethod(OgnlContext, Object, String, Object[])} instead.
     */
    public static Object callMethod(OgnlContext context, Object target, String methodName, String propertyName, Object[] args)
            throws OgnlException {
        return callMethod(context, target, methodName == null ? propertyName : methodName, args);
    }

    /**
     * Invokes the specified method against the target object.
     *
     * @param context    The current execution context.
     * @param target     The object to invoke the method on.
     * @param methodName Name of the method - as in "getValue" or "add", etc..
     * @param args       Optional arguments needed for method.
     * @return Result of invoking method.
     * @throws OgnlException For lots of different reasons.
     */
    public static Object callMethod(OgnlContext context, Object target, String methodName, Object[] args)
            throws OgnlException {
        if (target == null)
            throw new NullPointerException("target is null for method " + methodName);

        return getMethodAccessor(target.getClass()).callMethod(context, target, methodName, args);
    }

    public static Object callConstructor(OgnlContext context, String className, Object[] args)
            throws OgnlException {
        Throwable reason;
        Object[] actualArgs = args;

        try {
            Constructor<?> ctor = null;
            Class<?>[] ctorParameterTypes = null;
            Class<?> target = classForName(context, className);
            List<Constructor<?>> constructors = getConstructors(target);

            for (Constructor<?> constructor : constructors) {
                Class<?>[] cParameterTypes = getParameterTypes(constructor);

                if (areArgsCompatible(args, cParameterTypes)
                        && (ctor == null || isMoreSpecific(cParameterTypes, ctorParameterTypes))) {
                    ctor = constructor;
                    ctorParameterTypes = cParameterTypes;
                }
            }
            if (ctor == null) {
                actualArgs = new Object[args.length];
                if ((ctor = getConvertedConstructorAndArgs(context, target, constructors, args, actualArgs)) == null) {
                    throw new NoSuchMethodException();
                }
            }
            if (!isAccessible(context, target, ctor, null)) {
                throw new IllegalAccessException(
                        "access denied to " + target.getName() + "()");
            }
            return ctor.newInstance(actualArgs);
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException | InstantiationException e) {
            reason = e;
        } catch (InvocationTargetException e) {
            reason = e.getTargetException();
        }

        throw new MethodFailedException(className, "new", reason);
    }

    /**
     * Don't use this method as it doesn't check member access rights via {@link MemberAccess} interface
     *
     * @param context      the current execution context.
     * @param target       the object to invoke the property name get on.
     * @param propertyName the name of the property to be retrieved from target.
     * @return the result invoking property retrieval of propertyName for target.
     * @throws OgnlException          for lots of different reasons.
     * @throws IllegalAccessException if access not permitted.
     * @throws NoSuchMethodException  if no property accessor exists.
     * @throws IntrospectionException on errors using {@link Introspector}.
     */
    @Deprecated
    public static Object getMethodValue(OgnlContext context, Object target, String propertyName)
            throws OgnlException, IllegalAccessException, NoSuchMethodException, IntrospectionException {
        return getMethodValue(context, target, propertyName, false);
    }

    /**
     * If the checkAccessAndExistence flag is true this method will check to see if the method
     * exists and if it is accessible according to the context's MemberAccess. If neither test
     * passes this will return NotFound.
     *
     * @param context                 the current execution context.
     * @param target                  the object to invoke the property name get on.
     * @param propertyName            the name of the property to be retrieved from target.
     * @param checkAccessAndExistence true if this method should check access levels and existence for propertyName of target, false otherwise.
     * @return the result invoking property retrieval of propertyName for target.
     * @throws OgnlException          for lots of different reasons.
     * @throws IllegalAccessException if access not permitted.
     * @throws NoSuchMethodException  if no property accessor exists.
     */
    public static Object getMethodValue(OgnlContext context, Object target, String propertyName, boolean checkAccessAndExistence)
            throws OgnlException, IllegalAccessException, NoSuchMethodException {
        Object result = null;
        Class<?> targetClass = (target == null) ? null : target.getClass();
        Method m = (Method) firstMember(targetClass, propertyName, PropertyAccessKind.READ, PropertyCandidate.Step.ACCESSOR);
        if (m == null && !context.isIgnoreReadMethods())
            m = (Method) firstMember(targetClass, propertyName, PropertyAccessKind.READ, PropertyCandidate.Step.LENIENT);

        if (checkAccessAndExistence) {
            if ((m == null) || !isAccessible(context, target, m, propertyName)) {
                result = NotFound;
            }
        }
        if (result == null) {
            if (m != null) {
                result = invokeGetter(target, m, propertyName);
            } else {
                throw new NoSuchMethodException(propertyName);
            }
        }
        return result;
    }

    static Object invokeGetter(Object target, Method getter, String propertyName) throws OgnlException, IllegalAccessException {
        try {
            return invokeMethod(target, getter, NoArguments);
        } catch (InvocationTargetException ex) {
            throw new OgnlException(propertyName, ex.getTargetException());
        }
    }

    /**
     * Don't use this method as it doesn't check member access rights via {@link MemberAccess} interface
     *
     * @param context      the current execution context.
     * @param target       the object to invoke the property name get on.
     * @param propertyName the name of the property to be set for target.
     * @param value        the value to set for propertyName of target.
     * @return true if the operation succeeded, false otherwise.
     * @throws OgnlException for lots of different reasons.
     */
    @Deprecated
    public static boolean setMethodValue(OgnlContext context, Object target, String propertyName, Object value) throws OgnlException {
        return setMethodValue(context, target, propertyName, value, false);
    }

    public static boolean setMethodValue(OgnlContext context, Object target, String propertyName, Object value, boolean checkAccessAndExistence) throws OgnlException {
        boolean result = true;
        Method m = (Method) firstMember((target == null) ? null : target.getClass(), propertyName,
                PropertyAccessKind.WRITE, PropertyCandidate.Step.ACCESSOR);

        if (checkAccessAndExistence) {
            if ((m == null) || !isAccessible(context, target, m, propertyName)) {
                result = false;
            }
        }

        if (result) {
            if (m != null) {
                callSetter(context, target, m, propertyName, value);
            } else {
                result = false;
            }
        }

        return result;
    }

    static void callSetter(OgnlContext context, Object target, Method setter, String propertyName, Object value)
            throws OgnlException {
        callAppropriateMethod(context, target, target, setter.getName(), propertyName, Collections.nCopies(1, setter), new Object[]{value});
    }

    public static List<Constructor<?>> getConstructors(Class<?> targetClass) {
        return cache.getConstructor(targetClass);
    }

    public static Map<String, List<Method>> getMethods(Class<?> targetClass, boolean staticMethods) {
        DeclaredMethodCacheEntry.MethodType type = staticMethods ?
                DeclaredMethodCacheEntry.MethodType.STATIC :
                DeclaredMethodCacheEntry.MethodType.NON_STATIC;
        DeclaredMethodCacheEntry key = new DeclaredMethodCacheEntry(targetClass, type);
        return cache.getMethod(key);
    }

    /**
     * Backport of java.lang.reflect.Method#isDefault()
     * <p>
     * JDK8+ supports Default Methods for interfaces.  Default Methods are defined as:
     * public, non-abstract and declared within an interface (must also be non-static).
     *
     * @param method The Method to check against the requirements for a Default Method.
     * @return true If the Method qualifies as a Default Method, false otherwise.
     */
    private static boolean isDefaultMethod(Method method) {
        return ((method.getModifiers()
                & (Modifier.ABSTRACT | Modifier.PUBLIC | Modifier.STATIC)) == Modifier.PUBLIC)
                && method.getDeclaringClass().isInterface();
    }

    /**
     * Determine if the provided Method is a non-Default public Interface method.
     * <p>
     * Public non-Default Methods are defined as:
     * public, abstract, non-static and declared within an interface.
     *
     * @param method The Method to check against the requirements for a non-Default Method.
     * @return true If method qualifies as a non-Default public Interface method, false otherwise.
     * @since 3.1.25
     */
    private static boolean isNonDefaultPublicInterfaceMethod(Method method) {
        return ((method.getModifiers()
                & (Modifier.ABSTRACT | Modifier.PUBLIC | Modifier.STATIC)) == (Modifier.ABSTRACT | Modifier.PUBLIC))
                && method.getDeclaringClass().isInterface();
    }

    /*
     * @deprecated use {@link #getMethods(Class, boolean)} directly
     */
    @Deprecated
    public static Map<String, List<Method>> getAllMethods(Class<?> targetClass, boolean staticMethods) {
        return getMethods(targetClass, staticMethods);
    }

    public static List<Method> getMethods(Class<?> targetClass, String name, boolean staticMethods) {
        return getMethods(targetClass, staticMethods).get(name);
    }

    /*
     * @deprecated use {@link #getMethods(Class, String, boolean)} directly
     */
    @Deprecated
    public static List<Method> getAllMethods(Class<?> targetClass, String name, boolean staticMethods) {
        return getAllMethods(targetClass, staticMethods).get(name);
    }

    public static Map<String, Field> getFields(Class<?> targetClass) {
        return cache.getField(targetClass);
    }

    /**
     * Ignores the installed {@link PropertyResolver}.
     */
    public static Field getField(Class<?> inClass, String name) {
        Field field = getFields(inClass).get(name);

        if (field == null) {
            // if field is null, it should search along the superclasses
            Class<?> superClass = inClass.getSuperclass();
            while (superClass != null) {
                field = getFields(superClass).get(name);
                if (field != null) {
                    return field;
                }
                superClass = superClass.getSuperclass();
            }
        }
        return field;
    }

    /**
     * Don't use this method as it doesn't check member access rights via {@link MemberAccess} interface
     *
     * @param context      the current execution context.
     * @param target       the object to invoke the property name get on.
     * @param propertyName the name of the property to be set for target.
     * @return the result invoking field retrieval of propertyName for target.
     * @throws NoSuchFieldException if the field does not exist.
     */
    @Deprecated
    public static Object getFieldValue(OgnlContext context, Object target, String propertyName)
            throws NoSuchFieldException {
        return getFieldValue(context, target, propertyName, false);
    }

    public static Object getFieldValue(OgnlContext context, Object target, String propertyName,
                                       boolean checkAccessAndExistence)
            throws NoSuchFieldException {
        Object result = null;
        final Field f = (Field) firstMember((target == null) ? null : target.getClass(), propertyName,
                PropertyAccessKind.READ, PropertyCandidate.Step.FIELD);

        if (checkAccessAndExistence) {
            if ((f == null) || !isAccessible(context, target, f, propertyName)) {
                result = NotFound;
            }
        }
        if (result == null) {
            if (f == null) {
                throw new NoSuchFieldException(propertyName);
            } else {
                result = readField(context, target, f, propertyName);
            }
        }
        return result;
    }

    static Object readField(OgnlContext context, Object target, Field field, String propertyName)
            throws NoSuchFieldException {
        if (Modifier.isStatic(field.getModifiers())) {
            throw new NoSuchFieldException(propertyName);
        }
        final Object state = context.getMemberAccess().setup(context, target, field, propertyName);
        try {
            return field.get(target);
        } catch (IllegalAccessException ex) {
            throw new NoSuchFieldException(propertyName);
        } finally {
            context.getMemberAccess().restore(context, target, field, propertyName, state);
        }
    }


    /**
     * Don't use this method as it doesn't check member access rights via {@link MemberAccess} interface
     */
    @Deprecated
    public static boolean setFieldValue(OgnlContext context, Object target, String propertyName, Object value) throws OgnlException {
        return setFieldValue(context, target, propertyName, value, false);
    }

    public static boolean setFieldValue(OgnlContext context, Object target, String propertyName, Object value,
                                        boolean checkAccessAndExistence)
            throws OgnlException {
        final Field f = (Field) firstMember((target == null) ? null : target.getClass(), propertyName,
                PropertyAccessKind.WRITE, PropertyCandidate.Step.FIELD);

        return f != null && PropertyResolution.isAssignable(f)
                && (!checkAccessAndExistence || isAccessible(context, target, f, propertyName))
                && writeField(context, target, f, propertyName, value);
    }

    static boolean writeField(OgnlContext context, Object target, Field field, String propertyName, Object value)
            throws OgnlException {
        final Object state = context.getMemberAccess().setup(context, target, field, propertyName);
        try {
            boolean compatible = isTypeCompatible(value, field.getType());
            Object assigned = compatible ? value : getConvertedType(context, target, field, propertyName, value, field.getType());
            if (!compatible && assigned == null) {
                return false;
            }
            field.set(target, assigned);
            return true;
        } catch (IllegalAccessException ex) {
            throw new NoSuchPropertyException(target, propertyName, ex);
        } finally {
            context.getMemberAccess().restore(context, target, field, propertyName, state);
        }
    }

    /**
     * Ignores the installed {@link PropertyResolver}.
     */
    public static boolean isFieldAccessible(OgnlContext context, Object target, Class<?> inClass, String propertyName) {
        return isFieldAccessible(context, target, getField(inClass, propertyName), propertyName);
    }

    public static boolean isFieldAccessible(OgnlContext context, Object target, Field field, String propertyName) {
        return isAccessible(context, target, field, propertyName);
    }

    public static boolean hasField(OgnlContext context, Object target, Class<?> inClass, String propertyName) {
        return hasUsableCandidate(context, target, inClass, propertyName, PropertyAccessKind.READ,
                candidate -> candidate.step() == PropertyCandidate.Step.FIELD);
    }

    /**
     * Whether a field write of {@code propertyName} is one {@link #setFieldValue} would carry out, which
     * refuses a static or final field. {@link #hasField} checks presence and accessibility but not
     * those modifiers.
     */
    private static boolean hasSettableField(OgnlContext context, Object target, Class<?> inClass, String propertyName) {
        return hasUsableCandidate(context, target, inClass, propertyName, PropertyAccessKind.WRITE,
                candidate -> candidate.step() == PropertyCandidate.Step.FIELD);
    }

    /**
     * Whether a field read of {@code propertyName} is one {@link #getFieldValue} would carry out, which
     * refuses a static field. A final field is readable.
     */
    private static boolean hasReadableField(OgnlContext context, Object target, Class<?> inClass, String propertyName) {
        return hasUsableCandidate(context, target, inClass, propertyName, PropertyAccessKind.READ,
                candidate -> candidate.step() == PropertyCandidate.Step.FIELD
                        && !Modifier.isStatic(candidate.member().getModifiers()));
    }

    /**
     * Method name is getStaticField(), but actually behaves more like "getStaticFieldValue()".
     * <p>
     * Typical usage: Returns the value (not the actual {@link Field}) for the given (static) fieldName.
     * May return the {@link Enum} constant value for the given fieldName when className is an {@link Enum}.
     * May return a {@link Class} instance when the given fieldName is "class".
     * </p>
     *
     * @param context   The current ognl context
     * @param className The name of the class which contains the field
     * @param fieldName The name of the field whose value should be returned
     * @return The value of the (static) fieldName
     * @throws OgnlException for lots of different reasons.
     */
    public static Object getStaticField(OgnlContext context, String className, String fieldName)
            throws OgnlException {
        Exception reason;
        try {
            final Class<?> c = classForName(context, className);

            /*
             * Check for virtual static field "class"; this cannot interfere with normal static
             * fields because it is a reserved word.
             */
            if (fieldName.equals("class")) {
                return c;
            } else if (c.isEnum()) {
                try {
                    return Enum.valueOf((Class<? extends Enum>) c, fieldName);
                } catch (IllegalArgumentException e) {
                    // ignore it, try static field
                }
            }

            final Field f = getField(c, fieldName);
            if (f == null) {
                throw new NoSuchFieldException(fieldName);
            }
            if (!Modifier.isStatic(f.getModifiers())) {
                throw new OgnlException("Field " + fieldName + " of class " + className + " is not static");
            }

            Object result;
            if (isAccessible(context, null, f, null)) {
                final Object state = context.getMemberAccess().setup(context, null, f, null);
                try {
                    result = f.get(null);
                } finally {
                    context.getMemberAccess().restore(context, null, f, null, state);
                }
            } else {
                throw new IllegalAccessException("Access to " + fieldName + " of class " + className + " is forbidden");
            }

            return result;
        } catch (ClassNotFoundException | NoSuchFieldException | SecurityException | IllegalAccessException e) {
            reason = e;
        }

        throw new OgnlException("Could not get static field " + fieldName + " from class " + className, reason);
    }

    /**
     * Ignores the installed {@link PropertyResolver}.
     */
    public static List<Method> getDeclaredMethods(Class<?> targetClass, String propertyName, boolean findSets) {
        List<Method> methods = new ArrayList<>();
        List<String> methodNames = new ArrayList<>(4);
        for (String baseName : accessorBaseNames(propertyName)) {
            if (findSets) {
                methodNames.add(SET_PREFIX + baseName);
            } else {
                methodNames.add(IS_PREFIX + baseName);
                methodNames.add(GET_PREFIX + baseName);
            }
        }
        for (String methodName : methodNames) {
            DeclaredMethodCacheEntry key = new DeclaredMethodCacheEntry(targetClass);
            List<Method> methodList = cache.getMethod(key).get(methodName);
            if (methodList != null) {
                methods.addAll(methodList);
            }
        }

        return methods;
    }

    /**
     * Derives the accessor base name(s) for a property, spec-compliant first: for a name
     * like {@code uRange} both {@code uRange} (JavaBeans) and {@code URange} (naive
     * capitalization, e.g. Lombok) are returned.
     */
    private static List<String> accessorBaseNames(String propertyName) {
        String capitalized = Character.toUpperCase(propertyName.charAt(0)) + propertyName.substring(1);
        if (propertyName.length() > 1
                && Character.isLowerCase(propertyName.charAt(0))
                && Character.isUpperCase(propertyName.charAt(1))) {
            return Arrays.asList(propertyName, capitalized);
        }
        return Collections.singletonList(capitalized);
    }

    /**
     * Convenience used to check if a method is a synthetic method so as to avoid
     * calling un-callable methods.  These methods are not considered callable by
     * OGNL in almost all circumstances.
     * <p>
     * This method considers any synthetic method (even bridge methods) as being un-callable.
     * Even though synthetic and bridge methods can technically be called, by default
     * OGNL excludes them from consideration.
     * <p>
     * Synthetic methods should be excluded in general, since calling such methods
     * could introduce unanticipated risks.
     *
     * @param m The method to check.
     * @return True if the method should be callable (non-synthetic), false otherwise.
     */
    public static boolean isMethodCallable(Method m) {
        return !(m.isSynthetic() || m.isBridge());
    }

    /**
     * Convenience used to check if a method is either a non-synthetic method or
     * a bridge method.
     * <p>
     * Warning:  This method should <b>NOT</b> be used as a direct replacement for
     * {@link #isMethodCallable(Method)}.  Almost all OGNL processing assumes the
     * exclusion of synthetic methods in order to process correctly.  <b>Only</b>
     * use this method to determine method callability for any OGNL processing
     * after <b>careful</b> consideration.
     * <p>
     * This method considers synthetic methods that are not also bridge methods
     * as being un-callable.
     * <p>
     * Synthetic methods should be excluded in general, since calling such methods
     * could introduce unanticipated risks.
     *
     * @param m The method to check.
     * @return True if the method should be callable (non-synthetic or bridge), false otherwise.
     * @since 3.2.16
     */
    static boolean isMethodCallable_BridgeOrNonSynthetic(Method m) {
        return !m.isSynthetic() || m.isBridge();  // Reference: See PR#104.
    }

    /**
     * cache get methods. Ignores the installed {@link PropertyResolver}.
     *
     * @param targetClass  the Class to invoke the property name "getter" retrieval on.
     * @param propertyName the name of the property for which a "getter" is sought.
     * @return the Method representing a "getter" for propertyName of targetClass.
     */
    public static Method getGetMethod(Class<?> targetClass, String propertyName) {
        // Cache is a map in two levels, so we provide two keys (see comments in ClassPropertyMethodCache below)
        Method method = cacheGetMethod.get(targetClass, propertyName);
        if (method == ClassPropertyMethodCache.NULL_REPLACEMENT) {
            return null;
        }
        if (method != null)
            return method;

        method = _getGetMethod(targetClass, propertyName); // will be null if not found - will cache it anyway
        cacheGetMethod.put(targetClass, propertyName, method);

        return method;
    }

    /**
     * Returns a qualifying get (getter) method, if one is available for the given targetClass and propertyName.
     * <p>
     * Note: From OGNL 3.1.25 onward, this method will attempt to find the first get getter method(s) that match:
     * 1) First get (getter) method, whether public or not.
     * 2) First public get (getter) method, provided the method's declaring class is also public.
     * This may be the same as 1), if 1) is also public and its declaring class is also public.
     * 3) First public non-Default interface get (getter) method, provided the method's declaring class is also public.
     * The <b>order of preference (priority)<b> for the above matches will be <b>2</b> (1st public getter),
     * <b>3</b> (1st public non-Default interface getter), <b>1</b> (1st getter of any kind).
     * This updated methodology should help limit the need to modify method accessibility levels in some circumstances.
     *
     * @param targetClass  Class to search for a get method (getter).
     * @param propertyName Name of the property for the get method (getter).
     */
    private static Method _getGetMethod(Class<?> targetClass, String propertyName) {
        Method result;

        List<Method> methods = getDeclaredMethods(targetClass, propertyName, false /* find 'get' methods */);

        Method firstGetter = null;
        Method firstPublicGetter = null;
        Method firstNonDefaultPublicInterfaceGetter = null;
        for (Method method : methods) {
            Class<?>[] mParameterTypes = findParameterTypes(targetClass, method); //getParameterTypes(m);

            if (mParameterTypes.length == 0) {
                boolean declaringClassIsPublic = Modifier.isPublic(method.getDeclaringClass().getModifiers());
                if (firstGetter == null) {
                    firstGetter = method;
                    if (_useFirstMatchGetSetLookup) {
                        break;  // Stop looking (emulate original logic, return 1st match)
                    }
                }
                if (Modifier.isPublic(method.getModifiers()) && declaringClassIsPublic) {
                    firstPublicGetter = method;
                    break;  // Stop looking (this is the best possible match)
                }
                if (firstNonDefaultPublicInterfaceGetter == null && isNonDefaultPublicInterfaceMethod(method) && declaringClassIsPublic) {
                    firstNonDefaultPublicInterfaceGetter = method;
                }
            }
        }
        result = (firstPublicGetter != null) ?
                firstPublicGetter
                : (firstNonDefaultPublicInterfaceGetter != null) ? firstNonDefaultPublicInterfaceGetter
                : firstGetter;

        return result;
    }

    public static boolean isMethodAccessible(OgnlContext context, Object target, Method method, String propertyName) {
        return (method != null) && isAccessible(context, target, method, propertyName);
    }

    public static boolean hasGetMethod(OgnlContext context, Object target, Class<?> targetClass, String propertyName) {
        return hasUsableCandidate(context, target, targetClass, propertyName, PropertyAccessKind.READ,
                candidate -> candidate.step() == PropertyCandidate.Step.ACCESSOR);
    }

    /**
     * The first candidate the context may use, as evaluation picks it, except that a FIELD write whose value fails
     * conversion moves on to the next candidate, and for an INDEXED kind the overload called is chosen by the runtime
     * argument types, so it need not be the one returned. An accessible static field counts as usable on READ
     * (evaluation then throws), so this may return it while {@link #hasGetProperty} is false.
     *
     * @param context      reads only {@link OgnlContext#getMemberAccess()} and {@link OgnlContext#isIgnoreReadMethods()},
     *                     so {@code Ognl.createDefaultContext(target, memberAccess)} is enough
     * @param target       the runtime object; candidates resolve on {@code target.getClass()}, for a proxy the proxy class
     * @param propertyName the property name
     * @param kind         the access kind
     * @return the first usable candidate, or empty when there is none
     * @since 3.4.18
     */
    public static Optional<PropertyCandidate> firstUsableCandidate(OgnlContext context, Object target,
                                                                   String propertyName, PropertyAccessKind kind) {
        return Optional.ofNullable(firstUsable(context, target, propertyName, kind));
    }

    static PropertyCandidate firstUsable(OgnlContext context, Object target, String propertyName,
                                         PropertyAccessKind kind) {
        return PropertyResolution.firstUsable(context, target, propertyName,
                PropertyResolution.resolved((target == null) ? null : target.getClass(), propertyName, kind), kind, 0);
    }

    private static boolean hasUsableCandidate(OgnlContext context, Object target, Class<?> targetClass,
                                              String propertyName, PropertyAccessKind kind,
                                              Predicate<PropertyCandidate> filter) {
        return firstUsable(context, target, targetClass, propertyName, kind, filter) != null;
    }

    private static PropertyCandidate firstUsable(OgnlContext context, Object target, Class<?> targetClass,
                                                 String propertyName, PropertyAccessKind kind,
                                                 Predicate<PropertyCandidate> filter) {
        for (PropertyCandidate candidate : PropertyResolution.candidates(targetClass, propertyName, kind)) {
            if (filter.test(candidate) && PropertyResolution.isUsable(context, target, propertyName, candidate, kind)) {
                return candidate;
            }
        }
        return null;
    }

    private static Member firstMember(Class<?> targetClass, String propertyName, PropertyAccessKind kind,
                                      PropertyCandidate.Step step) {
        for (PropertyCandidate candidate : PropertyResolution.candidates(targetClass, propertyName, kind)) {
            if (candidate.step() == step) {
                return candidate.member();
            }
        }
        return null;
    }

    /**
     * cache set methods method. Ignores the installed {@link PropertyResolver}.
     *
     * @param context      the current execution context.
     * @param targetClass  the Class to invoke the property name "setter" retrieval on.
     * @param propertyName the name of the property for which a "setter" is sought.
     * @return the Method representing a "setter" for propertyName of targetClass.
     */
    public static Method getSetMethod(OgnlContext context, Class<?> targetClass, String propertyName) {
        // Cache is a map in two levels, so we provide two keys (see comments in ClassPropertyMethodCache below)
        Method method = cacheSetMethod.get(targetClass, propertyName);
        if (method == ClassPropertyMethodCache.NULL_REPLACEMENT) {
            return null;
        }
        if (method != null)
            return method;

        // By checking key existence now and not before calling 'get', we will save a map resolution 90% of the times
//        if (cacheSetMethod.containsKey(targetClass, propertyName))
//            return null;

        method = _getSetMethod(context, targetClass, propertyName); // will be null if not found - will cache it anyway
        cacheSetMethod.put(targetClass, propertyName, method);

        return method;
    }

    /**
     * Returns a qualifying set (setter) method, if one is available for the given targetClass and propertyName.
     * <p>
     * Note: From OGNL 3.1.25 onward, this method will attempt to find the first set setter method(s) that match:
     * 1) First set (setter) method, whether public or not.
     * 2) First public set (setter) method, provided the method's declaring class is also public.
     * This may be the same as 1), if 1) is also public and its declaring class is also public.
     * 3) First public non-Default interface set (setter) method, provided the method's declaring class is also public.
     * The <b>order of preference (priority)<b> for the above matches will be <b>2</b> (1st public setter),
     * <b>3</b> (1st public non-Default interface setter), <b>1</b> (1st setter of any kind).
     * This updated methodology should help limit the need to modify method accessibility levels in some circumstances.
     *
     * @param context      The current execution context.
     * @param targetClass  Class to search for a set method (setter).
     * @param propertyName Name of the property for the set method (setter).
     */
    private static Method _getSetMethod(OgnlContext context, Class<?> targetClass, String propertyName) {
        Method result;

        List<Method> methods = getDeclaredMethods(targetClass, propertyName, true /* find 'set' methods */);

        Method firstSetter = null;
        Method firstPublicSetter = null;
        Method firstNonDefaultPublicInterfaceSetter = null;
        for (Method method : methods) {
            Class<?>[] mParameterTypes = findParameterTypes(targetClass, method); //getParameterTypes(m);

            if (mParameterTypes.length == 1) {
                boolean declaringClassIsPublic = Modifier.isPublic(method.getDeclaringClass().getModifiers());
                if (firstSetter == null) {
                    firstSetter = method;
                    if (_useFirstMatchGetSetLookup) {
                        break;  // Stop looking (emulate original logic, return 1st match)
                    }
                }
                if (Modifier.isPublic(method.getModifiers()) && declaringClassIsPublic) {
                    firstPublicSetter = method;
                    break;  // Stop looking (this is the best possible match)
                }
                if (firstNonDefaultPublicInterfaceSetter == null && isNonDefaultPublicInterfaceMethod(method) && declaringClassIsPublic) {
                    firstNonDefaultPublicInterfaceSetter = method;
                }
            }
        }

        result = (firstPublicSetter != null) ? firstPublicSetter :
                (firstNonDefaultPublicInterfaceSetter != null) ? firstNonDefaultPublicInterfaceSetter : firstSetter;

        return result;
    }

    public static boolean hasSetMethod(OgnlContext context, Object target, Class<?> targetClass, String propertyName) {
        return hasUsableCandidate(context, target, targetClass, propertyName, PropertyAccessKind.WRITE,
                candidate -> candidate.step() == PropertyCandidate.Step.ACCESSOR);
    }

    public static boolean hasGetProperty(OgnlContext context, Object target, Object oname) throws IntrospectionException {
        Class<?> targetClass = (target == null) ? null : target.getClass();
        String name = oname.toString();

        return hasGetMethod(context, target, targetClass, name) || hasReadableField(context, target, targetClass, name);
    }

    public static boolean hasSetProperty(OgnlContext context, Object target, Object oname) throws IntrospectionException {
        Class<?> targetClass = (target == null) ? null : target.getClass();
        String name = oname.toString();

        return hasSetMethod(context, target, targetClass, name) || hasSettableField(context, target, targetClass, name);
    }

    /**
     * This method returns the property descriptors for the given class as a Map. Ignores the installed {@link PropertyResolver}.
     *
     * @param targetClass The class to get the descriptors for.
     * @return Map of property descriptors for class.
     */
    public static Map<String, PropertyDescriptor> getPropertyDescriptors(Class<?> targetClass) {
        return cache.getPropertyDescriptor(targetClass);
    }

    /**
     * This method returns a PropertyDescriptor for the given class and property name using a Map
     * lookup (using getPropertyDescriptorsMap()). Ignores the installed {@link PropertyResolver}.
     *
     * @param targetClass  the class to get the descriptors for.
     * @param propertyName the property name of targetClass for which a Descriptor is requested.
     * @return the PropertyDescriptor for propertyName of targetClass.
     * @throws OgnlException On general errors.
     */
    public static PropertyDescriptor getPropertyDescriptor(Class<?> targetClass, String propertyName) throws OgnlException {
        if (targetClass == null)
            return null;

        return getPropertyDescriptors(targetClass).get(propertyName);
    }

    public static PropertyDescriptor[] getPropertyDescriptorsArray(Class<?> targetClass) {
        Collection<PropertyDescriptor> propertyDescriptors = getPropertyDescriptors(targetClass).values();
        return propertyDescriptors.toArray(new PropertyDescriptor[0]);
    }

    /**
     * Gets the property descriptor with the given name for the target class given.
     *
     * @param targetClass Class for which property descriptor is desired
     * @param name        Name of property
     * @return PropertyDescriptor of the named property or null if the class has no property with
     * the given name
     */
    public static PropertyDescriptor getPropertyDescriptorFromArray(Class<?> targetClass, String name) {
        PropertyDescriptor result = null;
        PropertyDescriptor[] propertyDescriptors = getPropertyDescriptorsArray(targetClass);

        for (PropertyDescriptor propertyDescriptor : propertyDescriptors) {
            if (result != null) {
                break;
            }
            if (propertyDescriptor.getName().compareTo(name) == 0) {
                result = propertyDescriptor;
            }
        }
        return result;
    }

    public static void setMethodAccessor(Class<?> clazz, MethodAccessor accessor) {
        cache.setMethodAccessor(clazz, accessor);
    }

    public static MethodAccessor getMethodAccessor(Class<?> clazz)
            throws OgnlException {
        return cache.getMethodAccessor(clazz);
    }

    public static void setPropertyAccessor(Class<?> clazz, PropertyAccessor accessor) {
        cache.setPropertyAccessor(clazz, accessor);
    }

    public static PropertyAccessor getPropertyAccessor(Class<?> clazz)
            throws OgnlException {
        return cache.getPropertyAccessor(clazz);
    }

    public static ElementsAccessor getElementsAccessor(Class<?> clazz)
            throws OgnlException {
        return cache.getElementsAccessor(clazz);
    }

    public static void setElementsAccessor(Class<?> clazz, ElementsAccessor accessor) {
        cache.setElementsAccessor(clazz, accessor);
    }

    public static NullHandler getNullHandler(Class<?> clazz)
            throws OgnlException {
        return cache.getNullHandler(clazz);
    }

    public static void setNullHandler(Class<?> clazz, NullHandler handler) {
        cache.setNullHandler(clazz, handler);
    }

    public static Object getProperty(OgnlContext context, Object source, Object name)
            throws OgnlException {
        PropertyAccessor accessor;

        if (source == null) {
            throw new OgnlException("source is null for getProperty(null, \"" + name + "\")");
        }
        if ((accessor = getPropertyAccessor(getTargetClass(source))) == null) {
            throw new OgnlException("No property accessor for " + getTargetClass(source).getName());
        }

        return accessor.getProperty(context, source, name);
    }

    public static void setProperty(OgnlContext context, Object target, Object name, Object value)
            throws OgnlException {
        PropertyAccessor accessor;

        if (target == null) {
            throw new OgnlException("target is null for setProperty(null, \"" + name + "\", " + value + ")");
        }
        if ((accessor = getPropertyAccessor(getTargetClass(target))) == null) {
            throw new OgnlException("No property accessor for " + getTargetClass(target).getName());
        }

        accessor.setProperty(context, target, name, value);
    }

    /**
     * Determines the index property type, if any. Returns <code>INDEXED_PROPERTY_NONE</code> if
     * the property is not index-accessible as determined by OGNL or JavaBeans. If it is indexable
     * then this will return whether it is a JavaBeans indexed property, conforming to the indexed
     * property patterns (returns <code>INDEXED_PROPERTY_INT</code>) or if it conforms to the
     * OGNL arbitrary object indexable (returns <code>INDEXED_PROPERTY_OBJECT</code>).
     *
     * @param sourceClass the Class to invoke indexed property type retrieval on.
     * @param name        the name of the property for which an indexed property type is sought.
     * @return the indexed property type (int) for the property name of sourceClass. Returns <code>INDEXED_PROPERTY_NONE</code> if name is not an indexed property.
     * @throws OgnlException for lots of different reasons.
     */
    public static int getIndexedPropertyType(Class<?> sourceClass, String name) throws OgnlException {
        return getIndexedPropertyType(sourceClass, sourceClass, name);
    }

    static int getIndexedPropertyType(Class<?> descriptorClass, Class<?> targetClass, String name) throws OgnlException {
        int result = INDEXED_PROPERTY_NONE;

        try {
            PropertyDescriptor pd = getPropertyDescriptor(descriptorClass, name);
            if (pd != null) {
                if (pd instanceof IndexedPropertyDescriptor) {
                    result = INDEXED_PROPERTY_INT;
                } else {
                    if (pd instanceof ObjectIndexedPropertyDescriptor) {
                        result = INDEXED_PROPERTY_OBJECT;
                    }
                }
            }
            if (result != INDEXED_PROPERTY_NONE && targetClass != null
                    && PropertyResolution.candidates(targetClass, name, PropertyAccessKind.INDEXED_READ).isEmpty()
                    && PropertyResolution.candidates(targetClass, name, PropertyAccessKind.INDEXED_WRITE).isEmpty()) {
                result = INDEXED_PROPERTY_NONE;
            }
        } catch (Exception ex) {
            throw new OgnlException("problem determining if '" + name + "' is an indexed property", ex);
        }
        return result;
    }

    public static Object getIndexedProperty(OgnlContext context, Object source, String name, Object index)
            throws OgnlException {
        Object[] args = new Object[]{index};

        try {
            PropertyDescriptor pd = getPropertyDescriptor((source == null) ? null : source.getClass(), name);
            Method m;

            if (pd instanceof IndexedPropertyDescriptor) {
                m = ((IndexedPropertyDescriptor) pd).getIndexedReadMethod();
            } else {
                if (pd instanceof ObjectIndexedPropertyDescriptor) {
                    m = ((ObjectIndexedPropertyDescriptor) pd).getIndexedReadMethod();
                } else {
                    throw new OgnlException("property '" + name + "' is not an indexed property");
                }
            }

            return invokeIndexed(context, source, name, m, PropertyAccessKind.INDEXED_READ, args);

        } catch (OgnlException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OgnlException("getting indexed property descriptor for '" + name + "'", ex);
        }
    }

    public static void setIndexedProperty(OgnlContext context, Object source, String name, Object index, Object value) throws OgnlException {

        Object[] args = new Object[]{index, value};

        try {
            PropertyDescriptor pd = getPropertyDescriptor((source == null) ? null : source.getClass(), name);
            Method m;

            if (pd instanceof IndexedPropertyDescriptor) {
                m = ((IndexedPropertyDescriptor) pd).getIndexedWriteMethod();
            } else {
                if (pd instanceof ObjectIndexedPropertyDescriptor) {
                    m = ((ObjectIndexedPropertyDescriptor) pd).getIndexedWriteMethod();
                } else {
                    throw new OgnlException("property '" + name + "' is not an indexed property");
                }
            }

            invokeIndexed(context, source, name, m, PropertyAccessKind.INDEXED_WRITE, args);

        } catch (OgnlException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OgnlException("getting indexed property descriptor for '" + name + "'", ex);
        }
    }

    private static Object invokeIndexed(OgnlContext context, Object source, String name, Method descriptorMethod,
                                        PropertyAccessKind kind, Object[] args) throws OgnlException {
        String methodName = descriptorMethod.getName();
        if (propertyResolver.get() != DefaultPropertyResolver.INSTANCE) {
            requireOfferedOverload(context, source, name, methodName, kind, args);
        }
        return callMethod(context, source, methodName, args);
    }

    private static void requireOfferedOverload(OgnlContext context, Object source, String name, String methodName,
                                               PropertyAccessKind kind, Object[] args) throws OgnlException {
        Class<?> sourceClass = source.getClass();
        List<Method> overloads = getMethods(sourceClass, methodName, false);
        if (overloads == null || overloads.isEmpty()) {
            overloads = getMethods(sourceClass, methodName, true);
        }
        Method selected = getAppropriateMethod(context, source, source, null, methodName, overloads, args, new Object[args.length]);
        if (selected == null || !PropertyResolution.isListed(PropertyResolution.candidates(sourceClass, name, kind), selected)) {
            throw new OgnlException("indexed property '" + name + "' on " + sourceClass.getName() + " resolves to "
                    + (selected == null ? "no method" : selected.toString()) + ", which the PropertyResolver does not offer for " + kind);
        }
    }

    public static EvaluationPool getEvaluationPool() {
        return _evaluationPool;
    }

    /**
     * Registers the specified {@link ClassCacheInspector} with all class reflection based internal
     * caches.  This may have a significant performance impact so be careful using this in production scenarios.
     *
     * @param inspector The inspector instance that will be registered with all internal cache instances.
     */
    public static void setClassCacheInspector(ClassCacheInspector inspector) {
        cache.setClassCacheInspector(inspector);
    }

    public static Method getMethod(OgnlContext context, Class<?> target, String name, Node[] children, boolean includeStatic)
            throws Exception {
        Class<?>[] parms;
        if (children != null && children.length > 0) {
            parms = new Class[children.length];

            // used to reset context after loop
            Class<?> currType = context.getCurrentType();
            Class<?> currAccessor = context.getCurrentAccessor();
            Object cast = context.get(ExpressionCompiler.PRE_CAST);

            context.setCurrentObject(context.getRoot());
            context.setCurrentType(context.getRoot() != null ? context.getRoot().getClass() : null);
            context.setCurrentAccessor(null);
            context.setPreviousType(null);

            for (int i = 0; i < children.length; i++) {
                children[i].toGetSourceString(context, context.getRoot());
                parms[i] = context.getCurrentType();
            }

            context.put(ExpressionCompiler.PRE_CAST, cast);

            context.setCurrentType(currType);
            context.setCurrentAccessor(currAccessor);
            context.setCurrentObject(target);
        } else {
            parms = EMPTY_CLASS_ARRAY;
        }

        List<Method> methods = OgnlRuntime.getMethods(target, name, includeStatic);
        if (methods == null)
            return null;

        for (Method method : methods) {
            boolean varArgs = method.isVarArgs();

            if (parms.length != method.getParameterTypes().length && !varArgs)
                continue;

            Class<?>[] mparms = method.getParameterTypes();
            boolean matched = true;
            for (int p = 0; p < mparms.length; p++) {
                if (varArgs && mparms[p].isArray()) {
                    continue;
                }

                if (parms[p] == null) {
                    matched = false;
                    break;
                }

                if (parms[p] == mparms[p])
                    continue;

                if (mparms[p].isPrimitive()
                        && Character.TYPE != mparms[p] && Byte.TYPE != mparms[p]
                        && Number.class.isAssignableFrom(parms[p])
                        && OgnlRuntime.getPrimitiveWrapperClass(parms[p]) == mparms[p]) {
                    continue;
                }

                matched = false;
                break;
            }

            if (matched)
                return method;
        }

        return null;
    }

    private static boolean isAccessorFor(String methodName, String prefix, String property) {
        if (property.isEmpty()) {
            return false;
        }
        return methodName.equals(prefix + property)
                || methodName.equals(prefix + Character.toUpperCase(property.charAt(0)) + property.substring(1));
    }

    /**
     * Finds the best possible match for a method on the specified target class with a matching
     * name. Ignores the installed {@link PropertyResolver}.
     *
     * <p>
     * The name matched will also try different combinations like <code>is + name, has + name, get + name, etc..</code>
     * </p>
     *
     * @param target The class to find a matching method against.
     * @param name   The name of the method.
     * @return The most likely matching {@link Method}, or null if none could be found.
     */
    public static Method getReadMethod(Class<?> target, String name) {
        Method method = cacheReadMethod.get(target, name);
        if (method == ClassPropertyMethodCache.NULL_REPLACEMENT) {
            return null;
        }
        if (method != null) {
            return method;
        }

        method = getReadMethod(target, name, null);
        cacheReadMethod.put(target, name, method);

        return method;
    }

    /**
     * Ignores the installed {@link PropertyResolver}.
     */
    public static Method getReadMethod(Class<?> target, String name, Class<?>[] argClasses) {
        try {
            if (name.indexOf('"') >= 0)
                name = name.replaceAll("\"", "");

            Method[] methods = target.getMethods();

            // exact matches first
            ArrayList<Method> candidates = new ArrayList<>();

            for (Method method : methods) {
                // Consider bridge methods as callable (also) for Read methods.
                if (!isMethodCallable_BridgeOrNonSynthetic(method)) {
                    continue;
                }

                if ((method.getName().equals(name)
                        || isAccessorFor(method.getName(), "get", name)
                        || isAccessorFor(method.getName(), "has", name)
                        || isAccessorFor(method.getName(), "is", name))
                        && !method.getName().startsWith("set")) {
                    candidates.add(method);
                }
            }
            if (!candidates.isEmpty()) {
                MatchingMethod mm = findBestMethod(candidates, target, name, argClasses);
                if (mm != null)
                    return mm.mMethod;
            }

            for (Method method : methods) {
                // Consider bridge methods as callable (also) for Read methods.
                if (!isMethodCallable_BridgeOrNonSynthetic(method)) {
                    continue;
                }

                if (method.getName().equals(name)
                        && !method.getName().startsWith("set")
                        && !method.getName().startsWith("get")
                        && !method.getName().startsWith("is")
                        && !method.getName().startsWith("has")
                        && method.getReturnType() != Void.TYPE) {

                    if (!candidates.contains(method)) {
                        candidates.add(method);
                    }
                }
            }

            if (!candidates.isEmpty()) {
                MatchingMethod mm = findBestMethod(candidates, target, name, argClasses);
                if (mm != null)
                    return mm.mMethod;
            }

            // try one last time adding a get to beginning

            if (!name.startsWith("get")) {
                Method ret = OgnlRuntime.getReadMethod(target, "get" + name, argClasses);
                if (ret != null)
                    return ret;
            }

            if (!candidates.isEmpty()) {
                // we need to do conversions.
                // TODO we have to find out which conversions are possible!
                int reqArgCount = argClasses == null ? 0 : argClasses.length;
                for (Method m : candidates) {
                    if (m.getParameterTypes().length == reqArgCount)
                        return m;
                }
            }

        } catch (Throwable t) {
            throw OgnlOps.castToRuntime(t);
        }

        return null;
    }

    /**
     * Ignores the installed {@link PropertyResolver}.
     */
    public static Method getWriteMethod(Class<?> target, String name) {
        return getWriteMethod(target, name, null);
    }

    /**
     * Ignores the installed {@link PropertyResolver}.
     */
    public static Method getWriteMethod(Class<?> target, String name, Class<?>[] argClasses) {
        try {
            if (name.indexOf('"') >= 0) {
                name = name.replaceAll("\"", "");
            }

            BeanInfo info = Introspector.getBeanInfo(target);
            MethodDescriptor[] methods = info.getMethodDescriptors();

            ArrayList<Method> candidates = new ArrayList<>();

            for (MethodDescriptor method : methods) {
                // Consider bridge methods as callable (also) for Write methods.
                if (!isMethodCallable_BridgeOrNonSynthetic(method.getMethod())) {
                    continue;
                }

                if ((method.getName().equals(name)
                        || isAccessorFor(method.getName(), "set", name))
                        && !method.getName().startsWith("get")) {

                    candidates.add(method.getMethod());
                }
            }

            if (!candidates.isEmpty()) {
                MatchingMethod mm = findBestMethod(candidates, target, name, argClasses);
                if (mm != null)
                    return mm.mMethod;
            }

            // try again on pure class
            Method[] cmethods = target.getMethods();
            for (Method cmethod : cmethods) {
                // Consider bridge methods as callable (also) for Write methods.
                if (!isMethodCallable_BridgeOrNonSynthetic(cmethod)) {
                    continue;
                }

                if ((cmethod.getName().equals(name)
                        || isAccessorFor(cmethod.getName(), "set", name))
                        && !cmethod.getName().startsWith("get")) {

                    if (!candidates.contains(cmethod))
                        candidates.add(cmethod);
                }
            }

            if (!candidates.isEmpty()) {
                MatchingMethod mm = findBestMethod(candidates, target, name, argClasses);
                if (mm != null)
                    return mm.mMethod;
            }

            // try one last time adding a set to beginning
            if (!name.startsWith("set")) {
                Method ret = OgnlRuntime.getReadMethod(target, "set" + name, argClasses);
                if (ret != null)
                    return ret;
            }

            if (!candidates.isEmpty()) {
                // we need to do conversions.
                // TODO we have to find out which conversions are possible!
                int reqArgCount = argClasses == null ? 0 : argClasses.length;
                for (Method m : candidates) {
                    if (m.getParameterTypes().length == reqArgCount)
                        return m;
                }

                if (argClasses == null && candidates.size() == 1) {
                    // this seems to be the TestCase TestOgnlRuntime.test_Complicated_Inheritance() - is this a real world use case?
                    return candidates.get(0);
                }
            }
        } catch (Throwable t) {
            throw OgnlOps.castToRuntime(t);
        }

        return null;
    }

    public static PropertyDescriptor getProperty(Class<?> target, String name) {
        try {
            BeanInfo info = Introspector.getBeanInfo(target);

            PropertyDescriptor[] pds = info.getPropertyDescriptors();

            for (PropertyDescriptor pd : pds) {
                if (pd.getName().equals(name))
                    return pd;
            }

        } catch (Throwable t) {
            throw OgnlOps.castToRuntime(t);
        }

        return null;
    }

    public static boolean isBoolean(String expression) {
        if (expression == null)
            return false;

        return "true".equals(expression)
                || "false".equals(expression)
                || "!true".equals(expression)
                || "!false".equals(expression)
                || "(true)".equals(expression)
                || "!(true)".equals(expression)
                || "(false)".equals(expression)
                || "!(false)".equals(expression)
                || expression.startsWith("ognl.OgnlOps");
    }

    /**
     * Compares the {@link OgnlContext#getCurrentType()} and {@link OgnlContext#getPreviousType()} class types
     * on the stack to determine if a numeric expression should force object conversion.
     * <p>
     * Normally used in conjunction with the <code>forceConversion</code> parameter of
     * {@link OgnlRuntime#getChildSource(OgnlContext, Object, Node)}.
     * </p>
     *
     * @param context The current context.
     * @return True, if the class types on the stack wouldn't be comparable in a pure numeric expression such as <code>o1 &gt;= o2</code>.
     */
    public static boolean shouldConvertNumericTypes(OgnlContext context) {
        if (context.getCurrentType() == null || context.getPreviousType() == null)
            return true;

        if (context.getCurrentType() == context.getPreviousType()
                && context.getCurrentType().isPrimitive() && context.getPreviousType().isPrimitive())
            return false;

        return context.getCurrentType() != null && !context.getCurrentType().isArray()
                && context.getPreviousType() != null && !context.getPreviousType().isArray();
    }

    /**
     * Attempts to get the java source string represented by the specific child expression
     * via the {@link JavaSource#toGetSourceString(OgnlContext, Object)} interface method.
     *
     * @param context The ognl context to pass to the child.
     * @param target  The current object target to use.
     * @param child   The child expression.
     * @return The result of calling {@link JavaSource#toGetSourceString(OgnlContext, Object)} plus additional
     * enclosures of {@link OgnlOps#convertValue(Object, Class, boolean)} for conversions.
     */
    public static String getChildSource(OgnlContext context, Object target, Node child) {
        String pre = (String) context.get("_currentChain");
        if (pre == null)
            pre = "";

        try {
            child.getValue(context, target);
        } catch (NullPointerException e) {
            // ignore
        } catch (ArithmeticException e) {
            context.setCurrentType(int.class);
            return "0";
        } catch (Throwable t) {
            throw OgnlOps.castToRuntime(t);
        }

        String source;
        try {
            source = child.toGetSourceString(context, target);
        } catch (Throwable t) {
            throw OgnlOps.castToRuntime(t);
        }

        // handle root / method expressions that may not have proper root java source access

        if (!(child instanceof ASTConst)
                && (target == null || context.getRoot() != target)) {
            source = pre + source;
        }

        if (context.getRoot() != null) {
            source = ExpressionCompiler.getRootExpression(child, context.getRoot(), context) + source;
            context.setCurrentAccessor(context.getRoot().getClass());
        }

        if (child instanceof ASTChain) {
            String cast = (String) context.remove(ExpressionCompiler.PRE_CAST);
            if (cast == null)
                cast = "";

            source = cast + source;
        }

        if (source == null || source.trim().length() < 1)
            source = "null";

        return source;
    }


    /*
     * The idea behind this class is to provide a very fast way to cache getter/setter methods indexed by their class
     * and property name.
     *
     * Instead of creating any kind of complex key object (or a String key by appending class name and property), this
     * class directly uses the Class clazz and the String propertyName as keys of two levels of ConcurrentHashMaps,
     * so that it takes advantage of the fact that these two classes are immutable and that their respective hashCode()
     * and equals() methods are extremely fast and optimized. These two aspects should improve Map access performance.
     *
     * Also, using these structure instead of any other kind of key on a single-level map should save a lot of memory
     * given no specialized cache objects (be them of a specific CacheKey class or mere Strings) ever have to be created
     * for simply accessing the cache in search for a getter/setter method.
     *
     */
    private static final class ClassPropertyMethodCache {

        // ConcurrentHashMaps do not allow null keys or values, so we will use one of this class's own methods as
        // a replacement for signaling when the true cached value is 'null'
        private static final Method NULL_REPLACEMENT;

        private final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Method>> cache =
                new ConcurrentHashMap<>();

        static {
            try {
                NULL_REPLACEMENT =
                        ClassPropertyMethodCache.class.getDeclaredMethod("get", Class.class, String.class);
            } catch (NoSuchMethodException e) {
                throw new RuntimeException(e); // Will never happen, it's our own method, we know it exists
            }
        }

        ClassPropertyMethodCache() {
            super();
        }

        Method get(Class<?> clazz, String propertyName) {
            ConcurrentHashMap<String, Method> methodsByPropertyName = this.cache.get(clazz);
            if (methodsByPropertyName == null) {
                return null;
            }
            return methodsByPropertyName.get(propertyName);
        }

        void put(Class<?> clazz, String propertyName, Method method) {
            ConcurrentHashMap<String, Method> methodsByPropertyName = this.cache.get(clazz);
            if (methodsByPropertyName == null) {
                methodsByPropertyName = new ConcurrentHashMap<>();
                ConcurrentHashMap<String, Method> old = this.cache.putIfAbsent(clazz, methodsByPropertyName);
                if (null != old) {
                    methodsByPropertyName = old;
                }
            }
            if (methodsByPropertyName.size() >= MAX_CACHED_NAMES_PER_CLASS) {
                methodsByPropertyName.clear();
            }
            methodsByPropertyName.putIfAbsent(propertyName, (method == null ? NULL_REPLACEMENT : method));
        }


        /**
         * Allow clearing for the underlying cache of the ClassPropertyMethodCache.
         *
         * @since 3.1.25
         */
        void clear() {
            this.cache.clear();
        }

    }

    /**
     * Detect the (reported) Major Java version running OGNL.
     * <p>
     * Should support naming conventions of pre-JDK9 and JDK9+.
     * See <a href="https://openjdk.java.net/jeps/223">JEP 223: New Version-String Scheme</a> for details.
     *
     * @return Detected Major Java Version, or 5 (minimum supported version for OGNL) if unable to detect.
     * @since 3.1.25
     */
    static int detectMajorJavaVersion() {
        int majorVersion = -1;
        try {
            majorVersion = parseMajorJavaVersion(System.getProperty("java.version"));
        } catch (Exception ex) {
            // Unavailable (SecurityException, etc.)
        }
        if (majorVersion == -1) {
            majorVersion = 5;  // Return minimum supported Java version for OGNL
        }

        return majorVersion;
    }

    /**
     * Parse a Java version string to determine the Major Java version.
     * <p>
     * Should support naming conventions of pre-JDK9 and JDK9+.
     * See <a href="https://openjdk.java.net/jeps/223">JEP 223: New Version-String Scheme</a> for details.
     *
     * @return Detected Major Java Version, or 5 (minimum supported version for OGNL) if unable to detect.
     * @since 3.1.25
     */
    static int parseMajorJavaVersion(String versionString) {
        int majorVersion = -1;
        try {
            if (versionString != null && versionString.length() > 0) {
                final String[] sections = versionString.split("[.\\-+]");
                final int firstSection;
                final int secondSection;
                if (sections.length > 0) {  // Should not happen, guard anyway
                    if (sections[0].length() > 0) {
                        if (sections.length > 1 && sections[1].length() > 0) {
                            firstSection = Integer.parseInt(sections[0]);
                            if (sections[1].matches("\\d+")) {
                                secondSection = Integer.parseInt(sections[1]);
                            } else {
                                secondSection = -1;
                            }
                        } else {
                            firstSection = Integer.parseInt(sections[0]);
                            secondSection = -1;
                        }
                        if (firstSection == 1 && secondSection != -1) {
                            majorVersion = secondSection;  // Pre-JDK 9 versioning
                        } else {
                            majorVersion = firstSection;   // JDK9+ versioning
                        }
                    }
                }
            }
        } catch (Exception ex) {
            // Unavailable (NumberFormatException, etc.)
        }
        if (majorVersion == -1) {
            majorVersion = 5;  // Return minimum supported Java version for OGNL
        }

        return majorVersion;
    }

    /**
     * Returns the value of the flag indicating whether the JDK9+ access handler has been
     * been requested (it can then be used if the Major Java Version number is 9+).
     * <p>
     * Note: Value is controlled by a Java option flag {@link OgnlRuntime#USE_JDK9PLUS_ACCESS_HANDLER}.
     *
     * @return true if a request to use the JDK9+ access handler is requested, false otherwise (always use pre-JDK9 handler).
     * @since 3.1.25
     */
    public static boolean getUseJDK9PlusAccessHandlerValue() {
        return _useJDK9PlusAccessHandler;
    }

    /**
     * Returns the value of the flag indicating whether "stricter" invocation is
     * in effect or not.
     * <p>
     * Note: Value is controlled by a Java option flag {@link OgnlRuntime#USE_STRICTER_INVOCATION}.
     *
     * @return true if stricter invocation is in effect, false otherwise.
     * @since 3.1.25
     */
    public static boolean getUseStricterInvocationValue() {
        return _useStricterInvocation;
    }

    /**
     * Returns the value of the flag indicating whether the OGNL SecurityManager was disabled
     * on initialization or not.
     * <p>
     * Note: Value is controlled by a Java option flag {@link OgnlRuntime#OGNL_SECURITY_MANAGER} using
     * the value {@link OgnlRuntime#OGNL_SM_FORCE_DISABLE_ON_INIT}.
     *
     * @return true if OGNL SecurityManager was disabled on initialization, false otherwise.
     * @since 3.1.25
     * @deprecated will be removed in 3.5.x
     */
    @Deprecated
    public static boolean getDisableOgnlSecurityManagerOnInitValue() {
        return _disableOgnlSecurityManagerOnInit;
    }

    /**
     * Returns an indication as to whether the current state indicates the
     * JDK9+ (9 and later) access handler is being used / should be used.  This
     * is based on a combination of the detected Major Java Version and the
     * Java option flag {@link OgnlRuntime#USE_JDK9PLUS_ACCESS_HANDLER}.
     *
     * @return true if the JDK9 and later access handler is being used / should be used, false otherwise.
     * @since 3.1.25
     */
    public static boolean usingJDK9PlusAccessHandler() {
        return (_jdk9Plus && _useJDK9PlusAccessHandler);
    }

    /**
     * Returns the value of the flag indicating whether the old "first match" lookup for
     * getters/setters is in effect or not.
     * <p>
     * Note: Value is controlled by a Java option flag {@link OgnlRuntime#USE_FIRSTMATCH_GETSET_LOOKUP}.
     *
     * @return true if the old "first match" lookup is in effect, false otherwise.
     * @since 3.1.25
     */
    public static boolean getUseFirstMatchGetSetLookupValue() {
        return _useFirstMatchGetSetLookup;
    }

    /**
     * Returns true if the given member is accessible or can be made accessible
     * by this object.
     *
     * @param context      the current execution context.
     * @param target       the Object to test accessibility for.
     * @param member       the Member to test accessibility for.
     * @param propertyName the property to test accessibility for.
     * @return true if the target/member/propertyName is accessible in the context, false otherwise.
     */
    private static boolean isAccessible(OgnlContext context, Object target, Member member, String propertyName) {
        return context.getMemberAccess().isAccessible(context, target, member, propertyName);
    }
}
