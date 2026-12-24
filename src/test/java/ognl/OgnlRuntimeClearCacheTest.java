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

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Method;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;

/**
 * {@link OgnlRuntime#clearCache()} empties every lookup cache on its own (issue #788).
 */
public class OgnlRuntimeClearCacheTest {

    public static class Bean {
        private String name = "a name";

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    public static class GenericBase<T> {
        public void accept(T value) {
        }
    }

    public static class StringBean extends GenericBase<String> {
    }

    private final Bean bean = new Bean();
    private final OgnlContext context = (OgnlContext) Ognl.createDefaultContext(bean, new DefaultMemberAccess(false));

    @Before
    @After
    public void clearEverything() {
        OgnlRuntime.clearCache();
        OgnlRuntime.clearAdditionalCache();
    }

    @Test
    public void clearCacheDropsGetMethods() throws Exception {
        Method cached = OgnlRuntime.getGetMethod(context, Bean.class, "name");
        assertSame(cached, OgnlRuntime.getGetMethod(context, Bean.class, "name"));

        OgnlRuntime.clearCache();

        assertNotSame(cached, OgnlRuntime.getGetMethod(context, Bean.class, "name"));
    }

    @Test
    public void clearCacheDropsSetMethods() throws Exception {
        Method cached = OgnlRuntime.getSetMethod(context, Bean.class, "name");
        assertSame(cached, OgnlRuntime.getSetMethod(context, Bean.class, "name"));

        OgnlRuntime.clearCache();

        assertNotSame(cached, OgnlRuntime.getSetMethod(context, Bean.class, "name"));
    }

    @Test
    public void clearCacheDropsGenericParameterTypes() throws Exception {
        OgnlRuntime.findParameterTypes(StringBean.class, GenericBase.class.getMethod("accept", Object.class));
        assertEquals(1, OgnlRuntime._genericMethodParameterTypesCache.size());

        OgnlRuntime.clearCache();

        assertEquals(0, OgnlRuntime._genericMethodParameterTypesCache.size());
    }

    @Test
    public void clearAdditionalCacheStillWorksOnItsOwn() throws Exception {
        OgnlRuntime.findParameterTypes(StringBean.class, GenericBase.class.getMethod("accept", Object.class));
        assertEquals(1, OgnlRuntime._genericMethodParameterTypesCache.size());

        OgnlRuntime.clearAdditionalCache();

        assertEquals(0, OgnlRuntime._genericMethodParameterTypesCache.size());
    }

    @Test
    public void registeredHandlersSurviveClearCache() throws Exception {
        PropertyAccessor propertyAccessor = new ObjectPropertyAccessor();
        MethodAccessor methodAccessor = new ObjectMethodAccessor();
        ElementsAccessor elementsAccessor = new ObjectElementsAccessor();
        NullHandler nullHandler = new ObjectNullHandler();
        OgnlRuntime.setPropertyAccessor(Bean.class, propertyAccessor);
        OgnlRuntime.setMethodAccessor(Bean.class, methodAccessor);
        OgnlRuntime.setElementsAccessor(Bean.class, elementsAccessor);
        OgnlRuntime.setNullHandler(Bean.class, nullHandler);

        OgnlRuntime.clearCache();

        assertSame(propertyAccessor, OgnlRuntime.getPropertyAccessor(Bean.class));
        assertSame(methodAccessor, OgnlRuntime.getMethodAccessor(Bean.class));
        assertSame(elementsAccessor, OgnlRuntime.getElementsAccessor(Bean.class));
        assertSame(nullHandler, OgnlRuntime.getNullHandler(Bean.class));
    }
}
