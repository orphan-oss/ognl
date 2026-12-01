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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SuppressWarnings({"rawtypes", "unchecked"})
class NodeGuardEntryPointsTest {

    public static class Root {
        private final List<Object> list = new ArrayList<>(Arrays.asList("a", "b", "c"));
        private String name = "initial";

        public List<Object> getList() {
            return list;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    private static final String STATIC_FIELD = "@java.lang.Integer@MAX_VALUE";

    private final Root root = new Root();
    private final NodeGuard noMethod = NodeTypeGuard.denying(ASTMethod.class);
    private final NodeGuard noProperty = NodeTypeGuard.denying(ASTProperty.class);
    private final NodeGuard noStaticField = NodeTypeGuard.denying(ASTStaticField.class);
    private final NodeGuard anything = NodeTypeGuard.denying();

    private OgnlContext context(NodeGuard guard) {
        return Ognl.createDefaultContext(root, new DefaultMemberAccess(false), null, null, guard);
    }

    private Node compiled(String expression, NodeGuard guard) throws Exception {
        Node tree = Ognl.compileExpression(context(guard), root, expression);
        assertNotNull(tree.getAccessor());
        return tree;
    }

    @Test
    void treeCompiledWithoutAGuardIsRefusedOnGet() throws Exception {
        Node tree = compiled("list.size()", null);

        assertThrows(NodeNotAllowedException.class, () -> Ognl.getValue(tree, context(noMethod), root));
    }

    @Test
    void treeCompiledWithoutAGuardIsRefusedOnSet() throws Exception {
        Node tree = compiled("name", null);

        assertThrows(NodeNotAllowedException.class, () -> Ognl.setValue(tree, context(noProperty), root, "changed"));
        assertEquals("initial", root.getName());
    }

    @Test
    void treeCompiledUnderOneGuardIsRefusedUnderAnother() throws Exception {
        Node tree = compiled("list.size()", anything);

        assertThrows(NodeNotAllowedException.class, () -> Ognl.getValue(tree, context(noMethod), root));
    }

    @Test
    void compileExpressionIsRefused() throws Exception {
        assertThrows(NodeNotAllowedException.class,
                () -> Ognl.compileExpression(context(noMethod), root, "list.size()"));

        Node tree = (Node) Ognl.parseExpression("list.size()");
        assertThrows(NodeNotAllowedException.class, () -> OgnlRuntime.compileExpression(context(noMethod), tree, root));
        assertNull(tree.getAccessor());
    }

    @Test
    void isConstantIsGuarded() throws Exception {
        Object tree = Ognl.parseExpression(STATIC_FIELD);

        assertThrows(NodeNotAllowedException.class, () -> Ognl.isConstant(tree, context(noStaticField)));
        assertThrows(NodeNotAllowedException.class, () -> Ognl.isConstant(STATIC_FIELD, context(noStaticField)));
    }

    @Test
    void isSimplePropertyIsGuarded() throws Exception {
        Object tree = Ognl.parseExpression(STATIC_FIELD);

        assertThrows(NodeNotAllowedException.class, () -> Ognl.isSimpleProperty(tree, context(noStaticField)));
        assertThrows(NodeNotAllowedException.class, () -> Ognl.isSimpleProperty(STATIC_FIELD, context(noStaticField)));
    }

    @Test
    void isSimpleNavigationChainIsGuarded() throws Exception {
        Object tree = Ognl.parseExpression(STATIC_FIELD);

        assertThrows(NodeNotAllowedException.class, () -> Ognl.isSimpleNavigationChain(tree, context(noStaticField)));
        assertThrows(NodeNotAllowedException.class,
                () -> Ognl.isSimpleNavigationChain(STATIC_FIELD, context(noStaticField)));
    }

    @Test
    void allowedTreeStillUsesItsAccessor() throws Exception {
        Node tree = compiled("list.size()", anything);

        assertEquals(3, Ognl.getValue(tree, context(anything), root));
        assertEquals(Boolean.FALSE, Ognl.isConstant(tree, context(anything)));
    }

    @Test
    void compilerCalledDirectlyIsRefused() throws Exception {
        Node tree = (Node) Ognl.parseExpression("list.size()");

        assertThrows(NodeNotAllowedException.class,
                () -> OgnlRuntime.getCompiler().compileExpression(context(noMethod), tree, root));
        assertNull(tree.getAccessor());
    }

    @Test
    void requireAllowedRefusesAndAccepts() throws Exception {
        Node tree = (Node) Ognl.parseExpression("list.size()");

        assertThrows(NodeNotAllowedException.class, () -> OgnlRuntime.requireAllowed(context(noMethod), tree));
        OgnlRuntime.requireAllowed(context(anything), tree);
        OgnlRuntime.requireAllowed(context(null), tree);
    }
}
