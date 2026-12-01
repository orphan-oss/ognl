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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

final class NodeApproval {

    private NodeApproval() {
    }

    static <C extends OgnlContext<C>> void require(Node<C> node, C context) throws NodeNotAllowedException {
        NodeGuard<C> guard = context.getNodeGuard();
        if (guard == null || isApprovedBy(guard, node)) {
            return;
        }

        List<Node<C>> approved = new ArrayList<>();
        if (!collectAllowed(guard, topOf(node), node, approved)) {
            collectAllowed(guard, node, node, approved);
        }

        for (Node<C> each : approved) {
            if (each instanceof SimpleNode) {
                ((SimpleNode<C>) each).approvedBy = guard;
            }
        }
    }

    private static <C extends OgnlContext<C>> boolean collectAllowed(NodeGuard<C> guard, Node<C> start, Node<C> wanted, List<Node<C>> allowed) throws NodeNotAllowedException {
        boolean reachedWanted = false;
        Deque<Node<C>> pending = new ArrayDeque<>();
        pending.push(start);
        while (!pending.isEmpty()) {
            Node<C> current = pending.pop();
            if (!guard.isAllowed(current)) {
                throw new NodeNotAllowedException(current);
            }
            allowed.add(current);
            reachedWanted |= current == wanted;
            for (int i = current.jjtGetNumChildren() - 1; i >= 0; i--) {
                Node<C> child = current.jjtGetChild(i);
                if (child != null) {
                    pending.push(child);
                }
            }
        }
        return reachedWanted;
    }

    private static boolean isApprovedBy(NodeGuard<?> guard, Node<?> node) {
        return node instanceof SimpleNode && ((SimpleNode<?>) node).approvedBy == guard;
    }

    private static <C extends OgnlContext<C>> Node<C> topOf(Node<C> node) {
        Node<C> top = node;
        for (Node<C> parent = top.jjtGetParent(); parent != null; parent = top.jjtGetParent()) {
            top = parent;
        }
        return top;
    }
}
