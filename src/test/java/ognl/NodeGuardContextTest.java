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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

@SuppressWarnings({"rawtypes", "unchecked"})
class NodeGuardContextTest {

    private static class OldConstructorContext extends OgnlContext {
        OldConstructorContext(MemberAccess memberAccess, OgnlContext initialContext) {
            super(memberAccess, null, null, initialContext);
        }
    }

    private final MemberAccess memberAccess = new DefaultMemberAccess(false);
    private final ClassResolver classResolver = new DefaultClassResolver();
    private final NodeGuard guard = NodeTypeGuard.denying(ASTCtor.class);
    private final Object root = new Object();

    private OgnlContext guarded() {
        return Ognl.createDefaultContext(root, memberAccess, null, null, guard);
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
    void explicitGuardReplacesTheInheritedOne() {
        NodeGuard other = NodeTypeGuard.denying(ASTList.class);

        assertSame(other, Ognl.addDefaultContext(root, memberAccess, null, null, guarded(), other).getNodeGuard());
    }





}
