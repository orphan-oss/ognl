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

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * A {@link NodeGuard} configured with a set of node classes, used either as an allow-list or as a
 * deny-list.
 * <p>
 * A node matches a class of the set only when it is an instance of exactly that class: listing
 * {@link ASTVarRef} does not cover {@link ASTRootVarRef} or {@link ASTThisVarRef}.
 * <p>
 * An allow-list refuses every node class it does not name, including node classes added to OGNL
 * in a later version.
 */
public final class NodeTypeGuard implements NodeGuard {

    private final Set<Class<? extends Node>> types;
    private final boolean allowListed;

    private <T extends Node> NodeTypeGuard(Collection<Class<? extends T>> types, boolean allowListed) {
        Set<Class<? extends Node>> copy = new HashSet<>();
        for (Class<? extends Node> type : types) {
            copy.add(Objects.requireNonNull(type, "node type"));
        }
        this.types = copy;
        this.allowListed = allowListed;
    }

    /**
     * @param types the only node classes an expression may contain
     * @return a guard that refuses every node whose class is not one of the given ones
     */
    @SafeVarargs
    public static NodeTypeGuard allowing(Class<? extends Node>... types) {
        return new NodeTypeGuard(Arrays.asList(types), true);
    }

    /**
     * @param types the only node classes an expression may contain
     * @param <T>   the common supertype of the node classes
     * @return a guard that refuses every node whose class is not one of the given ones
     */
    public static <T extends Node> NodeTypeGuard allowing(Collection<Class<? extends T>> types) {
        return new NodeTypeGuard(types, true);
    }

    /**
     * @param types the node classes an expression must not contain
     * @return a guard that refuses every node whose class is one of the given ones
     */
    @SafeVarargs
    public static NodeTypeGuard denying(Class<? extends Node>... types) {
        return new NodeTypeGuard(Arrays.asList(types), false);
    }

    /**
     * @param types the node classes an expression must not contain
     * @param <T>   the common supertype of the node classes
     * @return a guard that refuses every node whose class is one of the given ones
     */
    public static <T extends Node> NodeTypeGuard denying(Collection<Class<? extends T>> types) {
        return new NodeTypeGuard(types, false);
    }

    @Override
    public boolean isAllowed(Node node) {
        return types.contains(node.getClass()) == allowListed;
    }
}
