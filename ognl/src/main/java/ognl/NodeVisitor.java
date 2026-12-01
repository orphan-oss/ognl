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
 * A visitor over the nodes of a parsed expression.
 * <p>
 * Every node class has its own {@code visit} method. Each of them is a default method that
 * delegates to the {@code visit} method of the node's superclass when that is a node class too
 * ({@link ASTRootVarRef} and {@link ASTThisVarRef} delegate to {@link #visit(ASTVarRef, Object)}),
 * and to {@link #visitNode(Node, Object)} otherwise. An implementation overrides the methods for
 * the node types it cares about and handles all the others in {@code visitNode}.
 * <p>
 * The visitor does not traverse the tree. An implementation that wants the children of a node
 * calls {@link Node#accept(NodeVisitor, Object)} on them itself.
 *
 * @param <C> the type of the context
 * @param <R> the type of the result
 * @param <P> the type of the argument passed through to every method
 * @see Node#accept(NodeVisitor, Object)
 */
public interface NodeVisitor<C extends OgnlContext<C>, R, P> {

    /**
     * Called for every node whose own {@code visit} method is not overridden, and for nodes
     * that are not one of OGNL's node classes.
     *
     * @param node the node being visited
     * @param data the argument given to {@link Node#accept(NodeVisitor, Object)}
     * @return the result of the visit
     * @throws OgnlException if the visit fails
     */
    R visitNode(Node<C> node, P data) throws OgnlException;

    default R visit(ASTAdd<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTAnd<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTAssign<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTBitAnd<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTBitNegate<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTBitOr<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTChain<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTConst<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTCtor<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTDivide<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTEq<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTEval<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTGreater<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTGreaterEq<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTIn<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTInstanceof<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTKeyValue<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTLess<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTLessEq<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTList<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTMap<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTMethod<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTMultiply<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTNegate<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTNot<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTNotEq<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTNotIn<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTOr<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTProject<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTProperty<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTRemainder<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTRootVarRef<C> node, P data) throws OgnlException {
        return visit((ASTVarRef<C>) node, data);
    }

    default R visit(ASTSelect<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTSelectFirst<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTSelectLast<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTSequence<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTShiftLeft<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTShiftRight<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTStaticField<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTStaticMethod<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTSubtract<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTTest<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTThisVarRef<C> node, P data) throws OgnlException {
        return visit((ASTVarRef<C>) node, data);
    }

    default R visit(ASTUnsignedShiftRight<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTVarRef<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTXor<C> node, P data) throws OgnlException {
        return visitNode(node, data);
    }
}
