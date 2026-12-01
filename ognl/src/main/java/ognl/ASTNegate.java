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

import java.io.Serial;

public class ASTNegate<C extends OgnlContext<C>> extends NumericExpression<C> {

    @Serial
    private static final long serialVersionUID = 4709735174162170536L;

    public ASTNegate(int id) {
        super(id);
    }

    public ASTNegate(OgnlParser p, int id) {
        super(p, id);
    }

    protected Object getValueBody(C context, Object source) throws OgnlException {
        return OgnlOps.negate(children[0].getValue(context, source));
    }

    public String toString() {
        return "-" + children[0];
    }

    public String toGetSourceString(C context, Object target) {
        String source = OgnlRuntime.getChildSource(context, target, children[0]);

        Class<?> bigClass = bigOperandClass(context);
        if (bigClass != null) {
            return toOpsUnarySourceString("negate", bigClass, context, target);
        }

        if (isCharOperand(context) || isOpsDelegated(children[0])) {
            return toOpsUnarySourceString("negate", context, target);
        }

        return toUnarySourceString("-", source, context, target);
    }

    @Override
    public boolean isOperation(C context) throws OgnlException {
        if (children.length == 1) {
            SimpleNode<C> child = (SimpleNode<C>) children[0];
            return child.isOperation(context) || !child.isConstant(context);
        }
        return super.isOperation(context);
    }

    @Override
    public <R, P> R accept(NodeVisitor<C, ? extends R, ? super P> visitor, P data) throws OgnlException {
        return visitor.visit(this, data);
    }
}
