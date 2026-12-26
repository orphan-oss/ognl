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
package ognl.test;

import ognl.DefaultMemberAccess;
import ognl.Node;
import ognl.Ognl;
import ognl.OgnlContext;
import ognl.test.objects.Root;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A constructor can be the first link of a settable chain: the setter constructs the object and then calls the
 * property setter on it (#729).
 */
class ConstructorChainCompileTest {

    public static int lastAssigned;

    public static class Target {
        public int getValue() {
            return 1;
        }

        public void setValue(int value) {
            lastAssigned = value;
        }
    }

    private OgnlContext context;
    private Root root;

    @BeforeEach
    void setUp() {
        root = new Root();
        context = Ognl.createDefaultContext(root, new DefaultMemberAccess(false));
        lastAssigned = 0;
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "new ognl.test.objects.Simple().intValue",
            "new ognl.test.objects.Simple(\"foo\", 1.0f, 2).intValue",
            "new ognl.test.objects.Simple().stringValue",
            "new ognl.test.objects.Simple().floatValue",
            "new ognl.test.objects.Simple()",
    })
    void chainStartingWithConstructorCompiles(String expression) throws Exception {
        Object interpreted = Ognl.getValue(expression, context, root);

        Node node = (Node) Ognl.compileExpression(context, root, expression);

        assertEquals(interpreted, node.getAccessor().get(context, root));
    }

    @Test
    void compiledSetterAssignsThroughAConstructedObject() throws Exception {
        Node node = (Node) Ognl.compileExpression(context, root,
                "new ognl.test.ConstructorChainCompileTest$Target().value");

        node.getAccessor().set(context, root, 42);

        assertEquals(42, lastAssigned);
    }
}
