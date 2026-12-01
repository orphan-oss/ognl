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

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SuppressWarnings({"rawtypes", "unchecked"})
class NodeGuardTypesTest {

    private static Node parse(String expression) throws OgnlException {
        return (Node) Ognl.parseExpression(expression);
    }

    @Test
    void allowListRefusesAnUnlistedType() throws Exception {
        NodeGuard guard = NodeTypeGuard.allowing(ASTProperty.class, ASTChain.class);

        Node chain = parse("a.b");
        assertTrue(guard.isAllowed(chain));
        assertTrue(guard.isAllowed(chain.jjtGetChild(0)));
        assertFalse(guard.isAllowed(parse("1 + 2")));
    }

    @Test
    void denyListRefusesAListedType() throws Exception {
        NodeGuard guard = NodeTypeGuard.denying(ASTShiftLeft.class);

        assertFalse(guard.isAllowed(parse("1 << 2")));
        assertTrue(guard.isAllowed(parse("1 + 2")));
    }

    @Test
    void matchingIsByExactClass() throws Exception {
        NodeGuard guard = NodeTypeGuard.denying(ASTVarRef.class);

        assertFalse(guard.isAllowed(parse("#a")));
        assertTrue(guard.isAllowed(parse("#root")));
        assertTrue(guard.isAllowed(parse("#this")));
    }

    @Test
    void typeGuardAcceptsACollectionAndCopiesIt() throws Exception {
        java.util.List<Class<? extends Node>> types = new java.util.ArrayList<>(Arrays.asList(ASTShiftLeft.class));
        NodeGuard denying = NodeTypeGuard.denying(types);
        NodeGuard allowing = NodeTypeGuard.allowing(types);
        types.clear();

        assertFalse(denying.isAllowed(parse("1 << 2")));
        assertTrue(allowing.isAllowed(parse("1 << 2")));
        assertFalse(allowing.isAllowed(parse("1 + 2")));
    }

    @Test
    void typeGuardAcceptsACollectionOfNarrowerClasses() throws Exception {
        java.util.Set<Class<? extends SimpleNode>> types = java.util.Collections.singleton(ASTShiftLeft.class);

        assertFalse(NodeTypeGuard.denying(types).isAllowed(parse("1 << 2")));
        assertTrue(NodeTypeGuard.allowing(types).isAllowed(parse("1 << 2")));
    }

    @Test
    void typeGuardRejectsANullType() {
        java.util.List<Class<? extends Node>> withNull = Arrays.asList(ASTCtor.class, null);

        assertThrows(NullPointerException.class, () -> NodeTypeGuard.denying(ASTCtor.class, null));
        assertThrows(NullPointerException.class, () -> NodeTypeGuard.allowing(withNull));
    }

    @Test
    void visitorGuardAllowsByDefault() throws Exception {
        NodeGuard guard = new AllowEverything();

        assertTrue(guard.isAllowed(parse("new int[9]")));
    }

    @Test
    void visitorGuardTypedRule() throws Exception {
        NodeGuard guard = new NoShiftLeft();

        assertFalse(guard.isAllowed(parse("1 << 2")));
        assertTrue(guard.isAllowed(parse("1 >> 2")));
    }

    @Test
    void visitorGuardRuleInspectingChildren() throws Exception {
        NodeGuard guard = new NoNestedList();

        assertTrue(guard.isAllowed(parse("{1, 2}")));
        assertFalse(guard.isAllowed(parse("{1, {2}}")));
    }

    @Test
    void visitorGuardTreatsExceptionAndNullAsRefusal() throws Exception {
        NodeGuard guard = new ThrowingAndNull();

        assertFalse(guard.isAllowed(parse("1 << 2")));
        assertFalse(guard.isAllowed(parse("1 >> 2")));
    }

    @Test
    void exceptionNamesTheClassAndNothingElse() throws Exception {
        NodeNotAllowedException e = new NodeNotAllowedException(parse("new int[9]"));

        assertEquals("Node type not allowed: ognl.ASTCtor", e.getMessage());
        assertSame(ASTCtor.class, e.getNodeClass());
    }

    private static class AllowEverything<C extends OgnlContext<C>> extends NodeVisitorGuard<C> {
    }

    private static class NoShiftLeft<C extends OgnlContext<C>> extends NodeVisitorGuard<C> {
        @Override
        public Boolean visit(ASTShiftLeft<C> node, Void data) {
            return false;
        }
    }

    private static class NoNestedList<C extends OgnlContext<C>> extends NodeVisitorGuard<C> {
        @Override
        public Boolean visit(ASTList<C> node, Void data) {
            for (int i = 0; i < node.jjtGetNumChildren(); i++) {
                if (node.jjtGetChild(i) instanceof ASTList) {
                    return false;
                }
            }
            return true;
        }
    }

    private static class ThrowingAndNull<C extends OgnlContext<C>> extends NodeVisitorGuard<C> {
        @Override
        public Boolean visit(ASTShiftLeft<C> node, Void data) throws OgnlException {
            throw new OgnlException("no");
        }

        @Override
        public Boolean visit(ASTShiftRight<C> node, Void data) {
            return null;
        }
    }
}
