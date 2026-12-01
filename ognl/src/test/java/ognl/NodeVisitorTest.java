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

import java.io.File;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

@SuppressWarnings({"rawtypes", "unchecked"})
class NodeVisitorTest {

    private static List<Class<? extends Node>> astClasses() throws Exception {
        File dir = new File(ASTConst.class.getResource("ASTConst.class").toURI()).getParentFile();
        String[] names = dir.list((d, name) -> name.startsWith("AST") && name.endsWith(".class") && !name.contains("$"));
        assertNotNull(names);
        Arrays.sort(names);
        List<Class<? extends Node>> result = new ArrayList<>();
        for (String name : names) {
            result.add(Class.forName("ognl." + name.substring(0, name.length() - ".class".length())).asSubclass(Node.class));
        }
        return result;
    }

    private static Node newNode(Class<? extends Node> type) throws Exception {
        return type.getConstructor(int.class).newInstance(0);
    }

    @Test
    void everyAstClassIsDiscovered() throws Exception {
        assertEquals(46, astClasses().size());
    }

    @Test
    void acceptDispatchesToTheOverloadForExactlyThatClass() throws Exception {
        for (Class<? extends Node> type : astClasses()) {
            List<Method> calls = new ArrayList<>();
            NodeVisitor visitor = (NodeVisitor) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class[]{NodeVisitor.class}, (proxy, method, args) -> {
                        calls.add(method);
                        return null;
                    });

            newNode(type).accept(visitor, null);

            assertEquals(1, calls.size(), type.getName());
            assertEquals("visit", calls.get(0).getName(), type.getName());
            assertSame(type, calls.get(0).getParameterTypes()[0], type.getName());
        }
    }

    @Test
    void visitorDeclaresAnOverloadForEveryAstClass() throws Exception {
        for (Class<? extends Node> type : astClasses()) {
            assertNotNull(NodeVisitor.class.getMethod("visit", type, Object.class));
        }
    }

    @Test
    void visitorOverridingNothingReceivesEveryNodeInVisitNode() throws Exception {
        List<Node> seen = new ArrayList<>();
        NodeVisitor visitor = (node, data) -> {
            seen.add(node);
            return null;
        };
        List<Node> nodes = new ArrayList<>();
        for (Class<? extends Node> type : astClasses()) {
            Node node = newNode(type);
            nodes.add(node);
            node.accept(visitor, null);
        }

        assertEquals(nodes, seen);
    }

    @Test
    void ruleOnVarRefAlsoReceivesRootAndThis() throws Exception {
        Set<Class<?>> inVarRef = new HashSet<>();
        Set<Class<?>> inVisitNode = new HashSet<>();
        NodeVisitor visitor = new NodeVisitor() {
            @Override
            public Object visitNode(Node node, Object data) {
                inVisitNode.add(node.getClass());
                return null;
            }

            @Override
            public Object visit(ASTVarRef node, Object data) {
                inVarRef.add(node.getClass());
                return null;
            }
        };
        for (Class<? extends Node> type : astClasses()) {
            newNode(type).accept(visitor, null);
        }

        assertEquals(new HashSet<>(Arrays.asList(ASTVarRef.class, ASTRootVarRef.class, ASTThisVarRef.class)), inVarRef);
        assertEquals(43, inVisitNode.size());
    }

    @Test
    void dataAndResultPassThrough() throws Exception {
        NodeVisitor visitor = (node, data) -> data + "!";

        Node node = (Node) Ognl.parseExpression("a");

        assertEquals("x!", node.accept(visitor, "x"));
    }

    @Test
    void foreignNodeLandsInVisitNode() throws Exception {
        Node foreign = (Node) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{Node.class},
                (proxy, method, args) -> method.isDefault() ? InvocationHandler.invokeDefault(proxy, method, args) : null);
        NodeVisitor visitor = (node, data) -> node;

        assertSame(foreign, foreign.accept(visitor, null));
    }
}
