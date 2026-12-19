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
package org.codehaus.groovy.classgen.asm;

import org.codehaus.groovy.ast.expr.MethodPointerExpression;
import org.codehaus.groovy.runtime.ScriptBytecodeAdapter;

import static org.codehaus.groovy.ast.ClassHelper.CLASS_Type;
import static org.codehaus.groovy.ast.ClassHelper.CLOSURE_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.isClassType;
import static org.codehaus.groovy.ast.ClassHelper.isObjectType;
import static org.codehaus.groovy.ast.tools.GeneralUtils.varX;

/**
 * Generates bytecode for method pointer expressions.
 *
 * @since 3.0.0
 */
public class MethodPointerExpressionWriter {

    private static final MethodCaller getMethodPointerFrom = MethodCaller.newStatic(ScriptBytecodeAdapter.class, "getMethodPointerFrom");

    /** The controller coordinating all bytecode writers for the current class. */
    protected final WriterController controller;

    /**
     * Creates a method pointer expression writer with the given controller.
     *
     * @param controller the writer controller
     */
    public MethodPointerExpressionWriter(final WriterController controller) {
        this.controller = controller;
    }

    /**
     * Generates bytecode for a method pointer expression.
     *
     * @param pointerOrReference the method pointer expression
     */
    public void writeMethodPointerExpression(final MethodPointerExpression pointerOrReference) {
        OperandStack operandStack = controller.getOperandStack();
        // the class that makes the closure: a call through it may use what that class may use
        BytecodeHelper.visitClassLiteral(controller.getMethodVisitor(), controller.getClassNode());
        operandStack.push(CLASS_Type);

        pointerOrReference.getExpression().visit(controller.getAcg());
        operandStack.box();

        var type = operandStack.getTopOperand();
        if (!isClassType(type) && !isObjectType(type)) {
            // GROOVY-5051, GROOVY-10568: retain static type
            controller.getAcg().loadWrapper(varX("", type));
        }

        operandStack.pushDynamicName(pointerOrReference.getMethodName());
        // delegate to ScriptBytecodeAdapter#getMethodPointerFrom
        getMethodPointerFrom.call(controller.getMethodVisitor());
        operandStack.replace(CLOSURE_TYPE, 3);
    }
}
