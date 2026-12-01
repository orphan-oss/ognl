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
 * delegates to the {@code visit} method of the node's superclass when the superclass has one
 * ({@link ASTRootVarRef} and {@link ASTThisVarRef} delegate to {@link #visit(ASTVarRef, Object)}),
 * and to {@link #visitNode(Node, Object)} otherwise. An implementation overrides the methods for
 * the node types it cares about and handles all the others in {@code visitNode}.
 * <p>
 * The visitor does not traverse the tree. An implementation that wants the children of a node
 * calls {@link Node#accept(NodeVisitor, Object)} on them itself.
 *
 * @param <R> the type of the result
 * @param <P> the type of the argument passed through to every method
 * @see Node#accept(NodeVisitor, Object)
 */
public interface NodeVisitor<R, P> {

    /**
     * Called for every node whose own {@code visit} method is not overridden, and for nodes
     * that are not one of OGNL's node classes.
     *
     * @param node the node being visited
     * @param data the argument given to {@link Node#accept(NodeVisitor, Object)}
     * @return the result of the visit
     * @throws OgnlException if the visit fails
     */
    R visitNode(Node node, P data) throws OgnlException;

    default R visit(ASTAdd node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTAnd node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTAssign node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTBitAnd node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTBitNegate node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTBitOr node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTChain node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTConst node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTCtor node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTDivide node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTEq node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTEval node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTGreater node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTGreaterEq node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTIn node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTInstanceof node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTKeyValue node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTLess node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTLessEq node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTList node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTMap node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTMethod node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTMultiply node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTNegate node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTNot node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTNotEq node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTNotIn node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTOr node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTProject node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTProperty node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTRemainder node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTRootVarRef node, P data) throws OgnlException {
        return visit((ASTVarRef) node, data);
    }

    default R visit(ASTSelect node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTSelectFirst node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTSelectLast node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTSequence node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTShiftLeft node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTShiftRight node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTStaticField node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTStaticMethod node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTSubtract node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTTest node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTThisVarRef node, P data) throws OgnlException {
        return visit((ASTVarRef) node, data);
    }

    default R visit(ASTUnsignedShiftRight node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTVarRef node, P data) throws OgnlException {
        return visitNode(node, data);
    }

    default R visit(ASTXor node, P data) throws OgnlException {
        return visitNode(node, data);
    }
}
