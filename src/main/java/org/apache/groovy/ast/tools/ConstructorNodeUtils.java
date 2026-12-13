/*
 *  Licensed to the Apache Software Foundation (ASF) under one
 *  or more contributor license agreements.  See the NOTICE file
 *  distributed with this work for additional information
 *  regarding copyright ownership.  The ASF licenses this file
 *  to you under the Apache License, Version 2.0 (the
 *  "License"); you may not use this file except in compliance
 *  with the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing,
 *  software distributed under the License is distributed on an
 *  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 *  KIND, either express or implied.  See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package org.apache.groovy.ast.tools;

import org.apache.groovy.lang.annotation.GroovyABI;
import org.codehaus.groovy.ast.ClassHelper;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.Parameter;
import org.codehaus.groovy.ast.PropertyNode;
import org.codehaus.groovy.ast.expr.ConstructorCallExpression;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.ast.expr.MethodCallExpression;
import org.codehaus.groovy.ast.expr.VariableExpression;
import org.codehaus.groovy.ast.stmt.BlockStatement;
import org.codehaus.groovy.ast.stmt.ExpressionStatement;
import org.codehaus.groovy.ast.stmt.Statement;
import org.codehaus.groovy.runtime.InvokerHelper;
import org.codehaus.groovy.transform.ImmutableASTTransformation;

import java.util.List;

import static java.util.stream.Collectors.toList;
import static org.apache.groovy.ast.tools.MethodCallUtils.appendS;
import static org.apache.groovy.ast.tools.MethodCallUtils.toStringX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.args;
import static org.codehaus.groovy.ast.tools.GeneralUtils.block;
import static org.codehaus.groovy.ast.tools.GeneralUtils.callX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.constX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.ctorX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.declS;
import static org.codehaus.groovy.ast.tools.GeneralUtils.forS;
import static org.codehaus.groovy.ast.tools.GeneralUtils.ifS;
import static org.codehaus.groovy.ast.tools.GeneralUtils.listX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.localVarX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.notX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.param;
import static org.codehaus.groovy.ast.tools.GeneralUtils.stmt;
import static org.codehaus.groovy.ast.tools.GeneralUtils.throwS;
import static org.codehaus.groovy.ast.tools.GeneralUtils.varX;

/**
 * Utility class for working with ConstructorNodes
 */
public class ConstructorNodeUtils {

    private ConstructorNodeUtils() { }

    private static final ClassNode EXCEPTION_TYPE = ClassHelper.make(IllegalArgumentException.class);
    private static final ClassNode IMMUTABLE_TYPE = ClassHelper.make(ImmutableASTTransformation.class);
    private static final ClassNode INVOKER_HELPER_TYPE = ClassHelper.make(InvokerHelper.class);
    private static final ClassNode STRING_BUILDER_TYPE = ClassHelper.make(StringBuilder.class);

    /**
     * Return the first statement from the constructor code if it is a call to super or this, otherwise null.
     *
     * @param code the code to check
     * @return the first statement if a special call or null
     */
    public static ConstructorCallExpression getFirstIfSpecialConstructorCall(final Statement code) {
        if (code == null) return null;

        if (code instanceof BlockStatement block) {
            final List<Statement> statementList = block.getStatements();
            if (statementList.isEmpty()) return null;
            // handle blocks of blocks
            return getFirstIfSpecialConstructorCall(statementList.get(0));
        }

        if (!(code instanceof ExpressionStatement)) return null;

        Expression expression = ((ExpressionStatement) code).getExpression();
        if (!(expression instanceof ConstructorCallExpression cce)) return null;
        if (cce.isSpecialCall()) return cce;
        return null;
    }

    /**
     * Creates a statement that validates named-argument keys against the supplied properties.
     *
     * @param namedArgs the map-style constructor arguments to validate
     * @param pojo whether the generated constructor targets a POJO-style immutable type
     * @param props the properties accepted by the constructor
     * @return a statement that performs the validation
     */
    @GroovyABI(since = "4.0.0")
    public static Statement checkPropNamesS(final VariableExpression namedArgs, final boolean pojo, final List<PropertyNode> props) {
        if (!pojo) {
            return stmt(callX(IMMUTABLE_TYPE, "checkPropNames", args(varX("this"), namedArgs)));
        }

        Expression validNames = localVarX("validNames", ClassHelper.LIST_TYPE);
        // a key is checked by its String form, which needs no cast through the runtime
        Parameter key = param(ClassHelper.OBJECT_TYPE, "arg");

        MethodCallExpression names = callX(namedArgs, "keySet");
        names.setImplicitThis(false);

        MethodCallExpression isNameValid = callX(validNames, "contains", callX(ClassHelper.STRING_TYPE, "valueOf", varX(key)));
        isNameValid.setImplicitThis(false);

        Expression sb = localVarX("sb", STRING_BUILDER_TYPE);
        Expression toString = pojo ? toStringX(sb) : callX(INVOKER_HELPER_TYPE, "toString", sb);
        Statement errorBlock = block(
                declS(sb, ctorX(STRING_BUILDER_TYPE)),
                appendS(sb, constX("Unknown named argument: ")),
                appendS(sb, callX(ClassHelper.STRING_TYPE, "valueOf", varX(key))),
                throwS(ctorX(EXCEPTION_TYPE, toString))
        );

        return block(
            declS(validNames, listX(props.stream().map(p -> constX(p.getName())).collect(toList()))),
            forS(key, names, ifS(notX(isNameValid), errorBlock))
        );
    }
}
