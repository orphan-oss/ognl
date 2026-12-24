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

import ognl.internal.ClassCache;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * The property lookup caches stay limited whatever names are looked up (issue #787).
 */
public class OgnlRuntimePropertyCacheLimitTest {

    private static final int LIMIT = OgnlRuntime.MAX_CACHED_NAMES_PER_CLASS;
    private static final int MANY = 2 * LIMIT + LIMIT / 2;

    public static class Parent {
        public String inherited = "from parent";
        public String shadowed = "from parent";
    }

    public static class Bean extends Parent {
        public String shadowed = "from bean";
        private String name = "a name";

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    public static class OtherBean {
        public String getTitle() {
            return "a title";
        }
    }

    private final Bean bean = new Bean();
    private final OgnlContext context = (OgnlContext) Ognl.createDefaultContext(bean, new DefaultMemberAccess(false));

    @Before
    @After
    public void clearCache() {
        OgnlRuntime.clearCache();
    }

    @Test
    public void checkingUnknownNamesKeepsTheCachesLimited() throws Exception {
        for (int i = 0; i < MANY; i++) {
            assertFalse(OgnlRuntime.hasGetProperty(context, bean, "unknown" + i));
            assertFalse(OgnlRuntime.hasSetProperty(context, bean, "unknown" + i));
        }

        assertCachesAreLimited();
    }

    @Test
    public void readingAndWritingUnknownNamesKeepsTheCachesLimited() {
        for (int i = 0; i < MANY; i++) {
            String name = "unknown" + i;
            assertThrows(NoSuchPropertyException.class, () -> Ognl.getValue(name, context, bean));
            assertThrows(NoSuchPropertyException.class, () -> Ognl.setValue(name, context, bean, "value"));
        }

        assertCachesAreLimited();
    }

    @Test
    public void namesUpToTheLimitStayCached() throws Exception {
        Set<String> names = new HashSet<>();
        for (int i = 0; i < LIMIT; i++) {
            names.add("unknown" + i);
            assertNull(OgnlRuntime.getGetMethod(context, Bean.class, "unknown" + i));
        }

        assertEquals(names, getters(Bean.class).keySet());
        assertEquals(names, declared(false, Bean.class).keySet());
    }

    @Test
    public void nameBeyondTheLimitStartsOverForThatClassOnly() throws Exception {
        OgnlRuntime.getGetMethod(context, OtherBean.class, "title");
        for (int i = 0; i < LIMIT; i++) {
            OgnlRuntime.getGetMethod(context, Bean.class, "unknown" + i);
        }

        OgnlRuntime.getGetMethod(context, Bean.class, "name");

        assertEquals(Collections.singleton("name"), getters(Bean.class).keySet());
        assertEquals(Collections.singleton("name"), declared(false, Bean.class).keySet());
        assertEquals(Collections.singleton("title"), getters(OtherBean.class).keySet());
        assertEquals(Collections.singleton("title"), declared(false, OtherBean.class).keySet());
    }

    @Test
    public void knownPropertiesStillWorkAfterTheirEntriesWereDropped() throws Exception {
        assertEquals("a name", Ognl.getValue("name", context, bean));
        for (int i = 0; i < MANY; i++) {
            OgnlRuntime.hasGetProperty(context, bean, "unknown" + i);
            OgnlRuntime.hasSetProperty(context, bean, "unknown" + i);
        }
        assertFalse(getters(Bean.class).containsKey("name"));

        Ognl.setValue("name", context, bean, "changed");

        assertEquals("changed", Ognl.getValue("name", context, bean));
        assertTrue(getters(Bean.class).containsKey("name"));
    }

    @Test
    public void fieldLookupStoresNoNames() {
        Field shadowed = OgnlRuntime.getField(Bean.class, "shadowed");
        assertSame(Bean.class, shadowed.getDeclaringClass());
        assertSame(shadowed, OgnlRuntime.getField(Bean.class, "shadowed"));
        assertSame(Parent.class, OgnlRuntime.getField(Bean.class, "inherited").getDeclaringClass());
        assertNull(OgnlRuntime.getField(Bean.class, "unknown"));

        assertFalse(OgnlRuntime.getFields(Bean.class).containsKey("unknown"));
        assertFalse(OgnlRuntime.getFields(Bean.class).containsKey("inherited"));
        assertFalse(OgnlRuntime.getFields(Parent.class).containsKey("unknown"));
        assertFalse(OgnlRuntime.getFields(Object.class).containsKey("unknown"));
    }

    @Test
    public void fieldLookupStillRefusesANullClass() {
        assertThrows(NullPointerException.class, () -> OgnlRuntime.getField(null, "name"));
    }

    private void assertCachesAreLimited() {
        assertLimited("getters", getters(Bean.class));
        assertLimited("setters", setters(Bean.class));
        assertLimited("declared getters", declared(false, Bean.class));
        assertLimited("declared setters", declared(true, Bean.class));
        assertEquals(Bean.class.getDeclaredFields().length, OgnlRuntime.getFields(Bean.class).size());
    }

    private static void assertLimited(String cache, Map<?, ?> names) {
        assertFalse(cache + " is empty", names.isEmpty());
        assertTrue(cache + " holds " + names.size(), names.size() <= LIMIT);
    }

    private static Map<?, ?> getters(Class<?> type) {
        return methodCache("cacheGetMethod", type);
    }

    private static Map<?, ?> setters(Class<?> type) {
        return methodCache("cacheSetMethod", type);
    }

    private static Map<?, ?> methodCache(String cacheName, Class<?> type) {
        try {
            Object methodCache = OgnlRuntime.class.getDeclaredField(cacheName).get(null);
            Field byClass = methodCache.getClass().getDeclaredField("cache");
            byClass.setAccessible(true);
            return (Map<?, ?>) ((Map<?, ?>) byClass.get(methodCache)).get(type);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static Map<?, ?> declared(boolean findSets, Class<?> type) {
        ClassCache cache = OgnlRuntime._declaredMethods[findSets ? 0 : 1];
        return (Map<?, ?>) cache.get(type);
    }
}
