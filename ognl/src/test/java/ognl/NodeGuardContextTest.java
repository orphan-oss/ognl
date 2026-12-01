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
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SuppressWarnings({"rawtypes", "unchecked", "removal"})
class NodeGuardContextTest {

    private static class OldConstructorContext extends OgnlContext {
        OldConstructorContext(MemberAccess memberAccess, Map initialContext) {
            super(memberAccess, null, null, initialContext);
        }
    }

    private final MemberAccess memberAccess = new DefaultMemberAccess(false);
    private final ClassResolver classResolver = new DefaultClassResolver();
    private final NodeGuard guard = NodeTypeGuard.denying(ASTCtor.class);
    private final Object root = new Object();

    @AfterEach
    void resetBuilderProvider() {
        Ognl.withBuilderProvider(null);
    }

    private OgnlContext guarded() {
        return Ognl.createDefaultContext(root, memberAccess, null, null, guard);
    }

    private void installProviderThatIgnoresTheGuard() {
        Ognl.withBuilderProvider(new OgnlContext.Builder(b -> {
            OgnlContext.Builder builder = (OgnlContext.Builder) b;
            return new OgnlContext(builder.getMemberAccess(), null, null).withRoot(builder.getRoot());
        }));
    }

    @Test
    void noGuardByDefault() {
        assertNull(Ognl.createDefaultContext(null, memberAccess).getNodeGuard());
    }

    @Test
    void createDefaultContextInstallsTheGuard() {
        assertSame(guard, guarded().getNodeGuard());
    }

    @Test
    void builderInstallsTheGuard() {
        OgnlContext context = (OgnlContext) Ognl.getBuilderProvider(memberAccess)
                .withMemberAccess(memberAccess)
                .withNodeGuard(guard)
                .build();

        assertSame(guard, context.getNodeGuard());
    }

    @Test
    void derivedContextInherits() {
        OgnlContext base = guarded();

        assertSame(guard, Ognl.addDefaultContext(root, base).getNodeGuard());
        assertSame(guard, Ognl.addDefaultContext(root, classResolver, base).getNodeGuard());
        assertSame(guard, Ognl.addDefaultContext(root, classResolver, null, base).getNodeGuard());
        assertSame(guard, Ognl.addDefaultContext(root, memberAccess, null, null, base).getNodeGuard());
        assertSame(guard, Ognl.addDefaultContext(root, memberAccess, null, null, base, null).getNodeGuard());
        assertSame(guard, new OgnlContext(memberAccess, null, null, base).getNodeGuard());
    }

    @Test
    void subclassUsingTheOldConstructorInherits() {
        assertSame(guard, new OldConstructorContext(memberAccess, guarded()).getNodeGuard());
    }

    @Test
    void withRootKeepsTheGuard() {
        assertSame(guard, guarded().withRoot("other").getNodeGuard());
    }

    @Test
    void explicitGuardReplacesTheInheritedOne() {
        NodeGuard other = NodeTypeGuard.denying(ASTList.class);

        assertSame(other, Ognl.addDefaultContext(root, memberAccess, null, null, guarded(), other).getNodeGuard());
    }

    @Test
    void plainMapInitialContextGivesNoGuard() {
        assertNull(Ognl.addDefaultContext(root, memberAccess, null, null, new HashMap<>()).getNodeGuard());
    }

    @Test
    void sharedBuilderDoesNotKeepTheGuard() {
        Ognl.withBuilderProvider(new OgnlContext.Builder(b -> {
            OgnlContext.Builder builder = (OgnlContext.Builder) b;
            return new OgnlContext(builder.getMemberAccess(), builder.getClassResolver(), builder.getTypeConverter(),
                    builder.getInitialContext(), builder.getNodeGuard()).withRoot(builder.getRoot());
        }));

        assertSame(guard, guarded().getNodeGuard());
        assertNull(Ognl.addDefaultContext(root, memberAccess, null, null, null).getNodeGuard());
    }

    @Test
    void providerThatIgnoresTheGuardThrows() {
        installProviderThatIgnoresTheGuard();

        assertThrows(IllegalStateException.class,
                () -> Ognl.addDefaultContext(root, memberAccess, null, null, null, guard));
        assertThrows(IllegalStateException.class,
                () -> Ognl.createDefaultContext(root, memberAccess, null, null, guard));
    }

    @Test
    void providerThatDropsAnInheritedGuardThrows() {
        OgnlContext base = guarded();
        installProviderThatIgnoresTheGuard();

        assertThrows(IllegalStateException.class,
                () -> Ognl.addDefaultContext(root, memberAccess, null, null, base));
        assertThrows(IllegalStateException.class, () -> Ognl.addDefaultContext(root, base));
    }

    @Test
    void providerWithNothingToIgnoreStillWorks() {
        installProviderThatIgnoresTheGuard();

        assertNotNull(Ognl.addDefaultContext(root, memberAccess, null, null, null));
        assertNotNull(Ognl.addDefaultContext(root, memberAccess, null, null, new HashMap<>()));
    }
}
