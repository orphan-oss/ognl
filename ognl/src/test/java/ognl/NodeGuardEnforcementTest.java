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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SuppressWarnings({"rawtypes", "unchecked"})
class NodeGuardEnforcementTest {

    public static class Root {
        private final List<Object> list = new ArrayList<>(Arrays.asList("a", "b", "c"));

        public List<Object> getList() {
            return list;
        }
    }

    private static class CountingGuard implements NodeGuard {
        private final NodeGuard delegate;
        private final AtomicInteger asked = new AtomicInteger();

        CountingGuard(NodeGuard delegate) {
            this.delegate = delegate;
        }

        @Override
        public boolean isAllowed(Node node) {
            asked.incrementAndGet();
            return delegate.isAllowed(node);
        }
    }

    private final Root root = new Root();
    private final NodeGuard noCtor = NodeTypeGuard.denying(ASTCtor.class);
    private final NodeGuard anything = NodeTypeGuard.denying();

    private OgnlContext context(NodeGuard guard) {
        return Ognl.createDefaultContext(root, new DefaultMemberAccess(false), null, null, guard);
    }

    private static Node parse(String expression) throws OgnlException {
        return (Node) Ognl.parseExpression(expression);
    }

    private static int size(Node node) {
        int size = 1;
        for (int i = 0; i < node.jjtGetNumChildren(); i++) {
            size += size(node.jjtGetChild(i));
        }
        return size;
    }

    private void assertRefused(String expression) {
        OgnlContext context = context(noCtor);
        NodeNotAllowedException e = assertThrows(NodeNotAllowedException.class,
                () -> Ognl.getValue("#seen = 1, (" + expression + ")", context, root));
        assertSame(ASTCtor.class, e.getNodeClass());
        assertNull(context.get("seen"));
    }

    @Test
    void wholeTreeIsRefusedBeforeAnythingRuns() {
        assertRefused("false ? new int[9] : 1");
    }

    @Test
    void allowedExpressionEvaluates() throws Exception {
        assertEquals(3, Ognl.getValue("1 + 2", context(noCtor), root));
    }

    @Test
    void noGuardMeansNoCheck() throws Exception {
        assertEquals(9, ((int[]) Ognl.getValue("new int[9]", context(null), root)).length);
    }

    @Test
    void setValueWithAStringIsRefused() {
        assertThrows(NodeNotAllowedException.class,
                () -> Ognl.setValue("list[new int[1].length]", context(noCtor), root, "x"));
        assertEquals("b", root.getList().get(1));
    }

    @Test
    void getValueWithATreeIsRefused() throws Exception {
        Node tree = parse("new int[9]");

        assertThrows(NodeNotAllowedException.class, () -> Ognl.getValue(tree, context(noCtor), root));
    }

    @Test
    void directNodeGetValueIsRefused() throws Exception {
        Node tree = parse("new int[9]");
        OgnlContext context = context(noCtor);

        assertThrows(NodeNotAllowedException.class, () -> tree.getValue(context, root));
    }

    @Test
    void directNodeSetValueIsRefused() throws Exception {
        Node tree = parse("list[new int[1].length]");
        OgnlContext context = context(noCtor);

        assertThrows(NodeNotAllowedException.class, () -> tree.setValue(context, root, "x"));
        assertEquals("b", root.getList().get(1));
    }

    @Test
    void childOfARefusedTreeIsRefusedWhenEvaluatedDirectly() throws Exception {
        Node tree = parse("1 + 2 + new int[9].length");
        Node harmlessChild = tree.jjtGetChild(0);
        OgnlContext context = context(noCtor);

        assertFalse(harmlessChild instanceof ASTCtor);
        assertThrows(NodeNotAllowedException.class, () -> harmlessChild.getValue(context, root));
    }

    @Test
    void stringEvaluatedAtRunTimeIsRefused() {
        OgnlContext context = context(noCtor);

        assertThrows(NodeNotAllowedException.class,
                () -> Ognl.getValue("#e = \"new int[9]\", (#e)(#root)", context, root));
    }

    @Test
    void nodeTakenFromAVariableIsRefused() throws Exception {
        OgnlContext context = context(noCtor);
        context.put("n", parse("new int[9]"));

        assertThrows(NodeNotAllowedException.class, () -> Ognl.getValue("#n(#root)", context, root));
    }

    @Test
    void lambdaIsRefusedWhereItIsDefined() {
        assertRefused("#f = :[new int[9]], #f(1)");
    }

    @Test
    void projectionBodyIsRefused() {
        assertRefused("list.{new int[1]}");
    }

    @Test
    void selectionBodyIsRefused() {
        assertRefused("list.{? new int[1].length == 1}");
    }

    @Test
    void approvalIsRemembered() throws Exception {
        CountingGuard guard = new CountingGuard(anything);
        Node tree = parse("list.{#this + 'x'}.size() + 1");

        for (int i = 0; i < 3; i++) {
            assertEquals(4, Ognl.getValue(tree, context(guard), root));
        }

        assertEquals(size(tree), guard.asked.get());
    }

    @Test
    void aDifferentGuardInstanceWalksAgain() throws Exception {
        CountingGuard first = new CountingGuard(anything);
        CountingGuard second = new CountingGuard(anything);
        Node tree = parse("1 + 2");

        Ognl.getValue(tree, context(first), root);
        Ognl.getValue(tree, context(second), root);
        Ognl.getValue(tree, context(first), root);

        assertEquals(size(tree), second.asked.get());
        assertEquals(2 * size(tree), first.asked.get());
    }

    @Test
    void lambdaCallDoesNotWalkAgain() throws Exception {
        CountingGuard guard = new CountingGuard(anything);
        Node tree = parse("#f = :[#this + 1], #f(1), #f(2)");

        assertEquals(3, Ognl.getValue(tree, context(guard), root));

        assertEquals(size(tree), guard.asked.get());
    }

    @Test
    void guardThrowingLeavesNothingApproved() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        NodeGuard guard = node -> {
            if (asked.incrementAndGet() == 3) {
                throw new IllegalStateException("broken guard");
            }
            return true;
        };
        Node tree = parse("#seen = 1, 2 + 3");
        OgnlContext context = context(guard);

        assertThrows(IllegalStateException.class, () -> Ognl.getValue(tree, context, root));
        assertNull(context.get("seen"));

        assertEquals(5, Ognl.getValue(tree, context, root));
        assertEquals(3 + size(tree), asked.get());
    }

    @Test
    void concurrentFirstEvaluationOfARefusedTree() throws Exception {
        int threads = 8;
        for (int round = 0; round < 50; round++) {
            Node tree = parse("#seen = 1, new int[9]");
            CountDownLatch start = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            try {
                List<Future<OgnlContext>> results = new ArrayList<>();
                for (int i = 0; i < threads; i++) {
                    results.add(pool.submit(() -> {
                        OgnlContext context = context(noCtor);
                        start.await();
                        assertThrows(NodeNotAllowedException.class, () -> tree.getValue(context, root));
                        return context;
                    }));
                }
                start.countDown();
                for (Future<OgnlContext> result : results) {
                    assertNull(result.get().get("seen"));
                }
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test
    void approvedTreeSerializesWithANonSerializableGuard() throws Exception {
        CountingGuard guard = new CountingGuard(anything);
        Node tree = parse("1 + 2");
        Ognl.getValue(tree, context(guard), root);

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(tree);
        }
        Node copy;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            copy = (Node) in.readObject();
        }

        assertEquals(3, Ognl.getValue(copy, context(guard), root));
        assertEquals(2 * size(tree), guard.asked.get());
    }

    @Test
    void deepTreeDoesNotOverflowTheWalk() throws Exception {
        int depth = 100_000;
        Node leaf = new ASTConst(0);
        Node top = leaf;
        for (int i = 0; i < depth; i++) {
            Node parent = new ASTNot(0);
            parent.jjtAddChild(top, 0);
            top.jjtSetParent(parent);
            top = parent;
        }
        CountingGuard guard = new CountingGuard(anything);

        NodeApproval.require(leaf, context(guard));

        assertEquals(depth + 1, guard.asked.get());
    }

    @Test
    void nodeWhoseParentDoesNotListItIsStillChecked() throws Exception {
        Node detached = parse("new int[9]");
        detached.jjtSetParent(parse("list"));
        OgnlContext context = context(noCtor);

        assertThrows(NodeNotAllowedException.class, () -> detached.getValue(context, root));
        assertThrows(NodeNotAllowedException.class, () -> Ognl.getValue(detached, context, root));
    }
}
