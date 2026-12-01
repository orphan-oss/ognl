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

/**
 * Decides which nodes, and therefore which language constructs, an expression may contain.
 * <p>
 * A guard is installed on an {@link OgnlContext}. Before OGNL evaluates or compiles a parsed
 * expression in that context, it asks the guard about every node of the tree, and refuses the
 * whole expression with a {@link NodeNotAllowedException} when one of them is not allowed. No part
 * of a refused expression is evaluated. Text that an expression parses and evaluates at run time
 * is an expression of its own, checked in the same way when it is evaluated.
 * <p>
 * OGNL remembers that a tree was approved by a guard instance, so the answer must depend only on
 * the node, its children and its parents, and must not change over time.
 * <p>
 * A guard restricts what an expression may be made of. It does not limit the time or memory an
 * allowed construct consumes, and it relies on a {@link MemberAccess} that keeps expressions away
 * from the classes of the {@code ognl} package.
 *
 * @param <C> the type of the context
 * @see NodeTypeGuard
 * @see NodeVisitorGuard
 */
public interface NodeGuard<C extends OgnlContext<C>> {

    /**
     * @param node a node of the expression about to be evaluated
     * @return true if the node may be part of the expression
     */
    boolean isAllowed(Node<C> node);
}
