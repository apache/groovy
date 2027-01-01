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
package org.codehaus.groovy.transform;

import groovy.transform.FloatMath;
import org.codehaus.groovy.ast.ASTNode;
import org.codehaus.groovy.ast.AnnotatedNode;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.control.CompilePhase;
import org.codehaus.groovy.control.SourceUnit;
import org.codehaus.groovy.transform.sc.StaticCompilationVisitor;

/**
 * Checks that code annotated with {@link FloatMath} is statically compiled. The static
 * compiler itself reads the annotation, so there is nothing to transform.
 */
@GroovyASTTransformation(phase = CompilePhase.CLASS_GENERATION)
public class FloatMathASTTransformation extends AbstractASTTransformation {

    /** {@inheritDoc} */
    @Override
    public void visit(final ASTNode[] nodes, final SourceUnit source) {
        init(nodes, source);
        AnnotatedNode target = (AnnotatedNode) nodes[1];
        if (!hasStaticallyCompiledCode(target)) {
            addError("@" + FloatMath.class.getSimpleName() + " requires static compilation, e.g. @CompileStatic", nodes[0]);
        }
    }

    private static boolean hasStaticallyCompiledCode(final AnnotatedNode node) {
        if (StaticCompilationVisitor.isStaticallyCompiled(node)) return true;
        return node instanceof ClassNode type
                && (type.getMethods().stream().anyMatch(StaticCompilationVisitor::isStaticallyCompiled)
                    || type.getDeclaredConstructors().stream().anyMatch(StaticCompilationVisitor::isStaticallyCompiled));
    }
}
