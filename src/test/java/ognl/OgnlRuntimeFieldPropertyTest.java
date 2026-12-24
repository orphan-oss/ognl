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

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * {@link OgnlRuntime#hasSetProperty} and {@link OgnlRuntime#hasGetProperty} must not promise a field access OGNL
 * refuses: a write to a static or final field, or a read of a static one. Such a field still counts when it has a
 * setter or getter, including one that only the case-insensitive accessor lookup finds.
 * <p>
 * Backport of #660 and #707 (issue #789).
 */
public class OgnlRuntimeFieldPropertyTest {

    private static final String[] FIELDS = {"finalField", "staticField", "plainField", "noSuchField"};

    public static class FieldsOnlyBean {
        public final String finalField = "final value";
        public static String staticField = "static value";
        public String plainField = "plain value";
    }

    public static class FinalFieldWithSetterBean {
        public final String range = "final value";

        public void setRange(String range) {
        }
    }

    public static class StaticFieldWithGetterBean {
        public static String range = "static value";

        public String getRange() {
            return "getter value";
        }
    }

    public static class LooselyNamedAccessorsBean {
        public final String vRange = "final value";
        public final String fluent = "final value";
        public final String cast = "final value";
        public final String pair = "final value";
        public static String wr = "static value";
        public static String aName = "static value";
        public static String COUNT = "static value";
        public static String sfl = "static value";
        public static String keyed = "static value";
        public static String SETTINGS = "static value";
        public static String GETAWAY = "static value";

        public void setVRange(String value) {
        }

        public void fluent(String value) {
        }

        public void setWR(String value) {
        }

        public void setPAIR(String first, String second) {
        }

        public String getAName() {
            return "getter value";
        }

        public String getCount() {
            return "getter value";
        }

        public String sfl() {
            return "getter value";
        }

        public String settings() {
            return "not a getter";
        }

        public void getaway(String value) {
        }

        public String getKEYED(String key) {
            return key;
        }
    }

    public static class TwoEqualGettersBean {
        public static boolean ready = true;

        public boolean isREADY() {
            return true;
        }

        public boolean hasREADY() {
            return true;
        }
    }

    private final FieldsOnlyBean bean = new FieldsOnlyBean();
    private final OgnlContext context = contextFor(bean, new DefaultMemberAccess(false));

    @Test
    public void finalFieldIsNotSettable() throws Exception {
        assertFalse(OgnlRuntime.hasSetProperty(context, bean, "finalField"));
    }

    @Test
    public void staticFieldIsNotSettable() throws Exception {
        assertFalse(OgnlRuntime.hasSetProperty(context, bean, "staticField"));
    }

    @Test
    public void staticFieldIsNotReadable() throws Exception {
        assertFalse(OgnlRuntime.hasGetProperty(context, bean, "staticField"));
    }

    @Test
    public void setterMakesAFinalFieldSettable() throws Exception {
        FinalFieldWithSetterBean target = new FinalFieldWithSetterBean();
        assertTrue(OgnlRuntime.hasSetProperty(context, target, "range"));
    }

    @Test
    public void getterMakesAStaticFieldReadable() throws Exception {
        StaticFieldWithGetterBean target = new StaticFieldWithGetterBean();
        assertTrue(OgnlRuntime.hasGetProperty(context, target, "range"));
    }

    @Test
    public void hasSetPropertyAgreesWithSetValue() throws Exception {
        for (String field : FIELDS) {
            assertEquals(field, canWrite(field), OgnlRuntime.hasSetProperty(context, bean, field));
        }
        assertTrue(OgnlRuntime.hasSetProperty(context, bean, "plainField"));
    }

    @Test
    public void hasGetPropertyAgreesWithGetValue() throws Exception {
        for (String field : FIELDS) {
            assertEquals(field, canRead(field), OgnlRuntime.hasGetProperty(context, bean, field));
        }
        assertTrue(OgnlRuntime.hasGetProperty(context, bean, "finalField"));
        assertTrue(OgnlRuntime.hasGetProperty(context, bean, "plainField"));
    }

    @Test
    public void looselyNamedSetterMakesARefusedFieldSettable() throws Exception {
        LooselyNamedAccessorsBean target = new LooselyNamedAccessorsBean();
        for (String property : new String[]{"vRange", "fluent", "wr"}) {
            Ognl.setValue(property, context, target, "written");
            assertTrue(property, OgnlRuntime.hasSetProperty(context, target, property));
        }
    }

    @Test
    public void looselyNamedGetterMakesAStaticFieldReadable() throws Exception {
        LooselyNamedAccessorsBean target = new LooselyNamedAccessorsBean();
        for (String property : new String[]{"aName", "COUNT", "sfl"}) {
            assertEquals(property, "getter value", Ognl.getValue(property, context, target));
            assertTrue(property, OgnlRuntime.hasGetProperty(context, target, property));
        }
    }

    @Test
    public void twoEquallyGoodLooselyNamedGettersDoNotFailTheCheck() throws Exception {
        assertTrue(OgnlRuntime.hasGetProperty(context, new TwoEqualGettersBean(), "ready"));
    }

    @Test
    public void methodWithOtherParameterCountIsNoAccessor() throws Exception {
        LooselyNamedAccessorsBean target = new LooselyNamedAccessorsBean();
        assertFalse(OgnlRuntime.hasSetProperty(context, target, "pair"));
        assertFalse(OgnlRuntime.hasSetProperty(context, target, "cast"));
        assertFalse(OgnlRuntime.hasGetProperty(context, target, "keyed"));
    }

    @Test
    public void methodNamedLikeTheOppositeAccessorIsNoAccessor() throws Exception {
        LooselyNamedAccessorsBean target = new LooselyNamedAccessorsBean();
        assertFalse(OgnlRuntime.hasGetProperty(context, target, "SETTINGS"));
        assertFalse(OgnlRuntime.hasSetProperty(context, target, "GETAWAY"));
    }

    @Test
    public void memberAccessStillDeniesALooselyNamedAccessor() throws Exception {
        LooselyNamedAccessorsBean target = new LooselyNamedAccessorsBean();
        OgnlContext denying = contextFor(target, new DefaultMemberAccess(false) {
            @Override
            public boolean isAccessible(Map context, Object target, Member member, String propertyName) {
                return member instanceof Field && super.isAccessible(context, target, member, propertyName);
            }
        });
        assertFalse(OgnlRuntime.hasSetProperty(denying, target, "vRange"));
        assertFalse(OgnlRuntime.hasGetProperty(denying, target, "aName"));
    }

    @Test
    public void staticFieldStaysReadableThroughStaticFieldSyntax() throws Exception {
        assertEquals("static value",
                Ognl.getValue("@ognl.OgnlRuntimeFieldPropertyTest$FieldsOnlyBean@staticField", context, bean));
    }

    @Test
    public void memberAccessStillDeniesAField() throws Exception {
        OgnlContext denying = contextFor(bean, new DefaultMemberAccess(false) {
            @Override
            public boolean isAccessible(Map context, Object target, Member member, String propertyName) {
                return !"plainField".equals(member.getName())
                        && super.isAccessible(context, target, member, propertyName);
            }
        });
        assertFalse(OgnlRuntime.hasGetProperty(denying, bean, "plainField"));
        assertFalse(OgnlRuntime.hasSetProperty(denying, bean, "plainField"));
        assertTrue(OgnlRuntime.hasGetProperty(denying, bean, "finalField"));
    }

    private static OgnlContext contextFor(Object root, MemberAccess memberAccess) {
        return (OgnlContext) Ognl.createDefaultContext(root, memberAccess);
    }

    private boolean canWrite(String property) {
        try {
            Ognl.setValue(property, context, bean, "written");
            return true;
        } catch (OgnlException e) {
            return false;
        }
    }

    private boolean canRead(String property) {
        try {
            Ognl.getValue(property, context, bean);
            return true;
        } catch (OgnlException e) {
            return false;
        }
    }
}
