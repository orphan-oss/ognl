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

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

/**
 * {@link OgnlRuntime#getWriteMethod(Class, String)} must look only at the methods of the given class, not at those of
 * {@link Class} (issue #800).
 */
public class OgnlRuntimeWriteMethodTest {

    public static class Bean {
        private String foo;

        public void setFoo(String foo) {
            this.foo = foo;
        }

        public void other(int i) {
        }
    }

    public static class Caster {
        public void cast(String value) {
        }
    }

    @Test
    public void namesOfClassMethodsFindNothing() {
        for (String name : namesOnlyClassHas()) {
            assertNull(name, OgnlRuntime.getWriteMethod(Bean.class, name));
        }
    }

    @Test
    public void setterIsStillFound() throws Exception {
        Method setter = Bean.class.getMethod("setFoo", String.class);

        assertEquals(setter, OgnlRuntime.getWriteMethod(Bean.class, "foo"));
        assertEquals(setter, OgnlRuntime.getWriteMethod(Bean.class, "setFoo"));
        assertEquals(setter, OgnlRuntime.getWriteMethod(Bean.class, "foo", new Class[]{String.class}));
    }

    @Test
    public void methodNamedLikeAClassMethodIsStillFound() throws Exception {
        assertEquals(Caster.class.getMethod("cast", String.class), OgnlRuntime.getWriteMethod(Caster.class, "cast"));
    }

    @Test
    public void settingANameOfAClassMethodReportsNoSuchProperty() {
        Bean bean = new Bean();
        Map context = Ognl.createDefaultContext(bean);

        for (String name : namesOnlyClassHas()) {
            assertThrows(name, NoSuchPropertyException.class, () -> Ognl.setValue(name, context, bean, "value"));
        }
    }

    private static Set<String> namesOnlyClassHas() {
        Set<String> names = new TreeSet<>();
        for (Method method : Class.class.getMethods()) {
            names.add(method.getName());
        }
        for (Method method : Bean.class.getMethods()) {
            names.remove(method.getName());
        }
        return names;
    }
}
