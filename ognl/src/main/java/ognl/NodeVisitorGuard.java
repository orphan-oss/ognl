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
 * Base class for a {@link NodeGuard} whose rules are written against node types.
 * <p>
 * Every node is allowed unless a {@code visit} method says otherwise. A subclass overrides the
 * {@code visit} methods of the node types it has a rule for and returns {@code false} to refuse
 * the node; a rule may look at the children and parents of the node it is given. A {@code visit}
 * method that returns {@code null} or throws an {@link OgnlException} refuses the node as well.
 * <p>
 * OGNL asks the guard about every node of a tree, so a rule does not need to visit the children
 * itself.
 *
 * @param <C> the type of the context
 */
public abstract class NodeVisitorGuard<C extends OgnlContext<C>> implements NodeGuard<C>, NodeVisitor<C, Boolean, Void> {

    @Override
    public boolean isAllowed(Node<C> node) {
        try {
            return Boolean.TRUE.equals(node.accept(this, null));
        } catch (OgnlException e) {
            return false;
        }
    }

    @Override
    public Boolean visitNode(Node<C> node, Void data) throws OgnlException {
        return Boolean.TRUE;
    }
}
