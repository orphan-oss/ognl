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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The property lookup caches stay limited whatever names are looked up (issue #787).
 */
class OgnlRuntimePropertyCacheLimitTest {

    private static final int LIMIT = OgnlRuntime.MAX_CACHED_NAMES_PER_CLASS;
    private static final int MANY = 2 * LIMIT + LIMIT / 2;

    public static class Bean {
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
    private final OgnlContext context = Ognl.createDefaultContext(bean);

    @BeforeEach
    @AfterEach
    void clearCache() {
        OgnlRuntime.clearCache();
    }

    @Test
    void checkingUnknownNamesKeepsTheCachesLimited() throws Exception {
        for (int i = 0; i < MANY; i++) {
            assertFalse(OgnlRuntime.hasGetProperty(context, bean, "unknown" + i));
            assertFalse(OgnlRuntime.hasSetProperty(context, bean, "unknown" + i));
        }

        assertCachesAreLimited();
    }

    @Test
    void readingAndWritingUnknownNamesKeepsTheCachesLimited() throws Exception {
        for (int i = 0; i < MANY; i++) {
            String name = "unknown" + i;
            assertThrows(NoSuchPropertyException.class, () -> Ognl.getValue(name, context, bean));
            assertThrows(NoSuchPropertyException.class, () -> Ognl.setValue(name, context, bean, "value"));
        }

        assertCachesAreLimited();
        assertLimited("read methods", methods("cacheReadMethod", Bean.class));
    }

    @Test
    void everyKindOfPropertyResolutionIsLimited() throws Exception {
        for (PropertyAccessKind kind : PropertyAccessKind.values()) {
            for (int i = 0; i < MANY; i++) {
                PropertyResolution.candidates(Bean.class, "unknown" + i, kind);
            }
            assertLimited(kind.name(), resolutions(kind, Bean.class));
        }
    }

    @Test
    void namesUpToTheLimitStayCached() throws Exception {
        Set<String> names = new HashSet<>();
        for (int i = 0; i < LIMIT; i++) {
            names.add("unknown" + i);
            OgnlRuntime.hasGetProperty(context, bean, "unknown" + i);
        }

        assertEquals(names, methods("cacheGetMethod", Bean.class).keySet());
        assertEquals(names, resolutions(PropertyAccessKind.READ, Bean.class).keySet());
    }

    @Test
    void nameBeyondTheLimitStartsOverForThatClassOnly() throws Exception {
        OgnlRuntime.hasGetProperty(context, new OtherBean(), "title");
        for (int i = 0; i < LIMIT; i++) {
            OgnlRuntime.hasGetProperty(context, bean, "unknown" + i);
        }

        assertTrue(OgnlRuntime.hasGetProperty(context, bean, "name"));

        assertEquals(Collections.singleton("name"), methods("cacheGetMethod", Bean.class).keySet());
        assertEquals(Collections.singleton("name"), resolutions(PropertyAccessKind.READ, Bean.class).keySet());
        assertEquals(Collections.singleton("title"), methods("cacheGetMethod", OtherBean.class).keySet());
        assertEquals(Collections.singleton("title"), resolutions(PropertyAccessKind.READ, OtherBean.class).keySet());
    }

    @Test
    void knownPropertiesStillWorkAfterTheirEntriesWereDropped() throws Exception {
        assertEquals("a name", Ognl.getValue("name", context, bean));
        for (int i = 0; i < MANY; i++) {
            OgnlRuntime.hasGetProperty(context, bean, "unknown" + i);
            OgnlRuntime.hasSetProperty(context, bean, "unknown" + i);
        }
        assertFalse(resolutions(PropertyAccessKind.READ, Bean.class).containsKey("name"));

        Ognl.setValue("name", context, bean, "changed");

        assertEquals("changed", Ognl.getValue("name", context, bean));
        assertTrue(resolutions(PropertyAccessKind.READ, Bean.class).containsKey("name"));
    }

    private static void assertCachesAreLimited() throws Exception {
        assertLimited("getters", methods("cacheGetMethod", Bean.class));
        assertLimited("setters", methods("cacheSetMethod", Bean.class));
        assertLimited("read resolutions", resolutions(PropertyAccessKind.READ, Bean.class));
        assertLimited("write resolutions", resolutions(PropertyAccessKind.WRITE, Bean.class));
    }

    private static void assertLimited(String cache, Map<?, ?> names) {
        assertFalse(names.isEmpty(), cache + " is empty");
        assertTrue(names.size() <= LIMIT, cache + " holds " + names.size());
    }

    private static Map<?, ?> methods(String cacheName, Class<?> type) throws ReflectiveOperationException {
        Object methodCache = OgnlRuntime.class.getDeclaredField(cacheName).get(null);
        Field byClass = methodCache.getClass().getDeclaredField("cache");
        byClass.setAccessible(true);
        return (Map<?, ?>) ((Map<?, ?>) byClass.get(methodCache)).get(type);
    }

    private static Map<?, ?> resolutions(PropertyAccessKind kind, Class<?> type) throws ReflectiveOperationException {
        Method byClass = PropertyResolution.class.getDeclaredMethod("byClass", PropertyAccessKind.class);
        byClass.setAccessible(true);
        return (Map<?, ?>) ((Map<?, ?>) byClass.invoke(null, kind)).get(type);
    }
}
