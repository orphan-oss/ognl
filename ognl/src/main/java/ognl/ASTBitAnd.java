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

public class ASTBitAnd<C extends OgnlContext<C>> extends NumericExpression<C> {

    @Serial
    private static final long serialVersionUID = -2637835347939234142L;

    public ASTBitAnd(int id) {
        super(id);
    }

    public ASTBitAnd(OgnlParser p, int id) {
        super(p, id);
    }

    public void jjtClose() {
        flattenTree();
    }

    protected Object getValueBody(C context, Object source) throws OgnlException {
        Object result = children[0].getValue(context, source);
        for (int i = 1; i < children.length; ++i)
            result = OgnlOps.binaryAnd(result, children[i].getValue(context, source));
        return result;
    }

    @Override
    protected String getOgnlOpsMethod() {
        return "binaryAnd";
    }

    public String getExpressionOperator(int index) {
        return "&";
    }

    // Java rejects a floating operand of &, where OgnlOps truncates it to long
    public String coerceToNumeric(String source, C context, Node<C> child) {
        Object operand = context.getCurrentObject();
        String ret = super.coerceToNumeric(source, context, child);
        if (operand instanceof Integer || operand instanceof Long || operand instanceof Short || operand instanceof Byte) {
            return ret;
        }
        return "(long)" + ret;
    }

    @Override
    public <R, P> R accept(NodeVisitor<C, ? extends R, ? super P> visitor, P data) throws OgnlException {
        return visitor.visit(this, data);
    }
}
