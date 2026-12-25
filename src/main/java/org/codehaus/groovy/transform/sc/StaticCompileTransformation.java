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
package org.codehaus.groovy.transform.sc;

import groovy.transform.CompileStatic;
import groovy.transform.TypeCheckingMode;
import org.codehaus.groovy.ast.ASTNode;
import org.codehaus.groovy.ast.AnnotatedNode;
import org.codehaus.groovy.ast.AnnotationNode;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.MethodNode;
import org.codehaus.groovy.ast.expr.ConstantExpression;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.ast.expr.PropertyExpression;
import org.codehaus.groovy.classgen.asm.WriterControllerFactory;
import org.codehaus.groovy.classgen.asm.sc.StaticTypesWriterControllerFactoryImpl;
import org.codehaus.groovy.control.CompilePhase;
import org.codehaus.groovy.control.SourceUnit;
import org.codehaus.groovy.transform.GroovyASTTransformation;
import org.codehaus.groovy.transform.StaticTypesTransformation;
import org.codehaus.groovy.transform.sc.transformers.StaticCompilationTransformer;
import org.codehaus.groovy.transform.stc.StaticTypeCheckingVisitor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.codehaus.groovy.transform.sc.StaticCompilationMetadataKeys.STATIC_COMPILE_NODE;

/**
 * Handles the implementation of the {@link CompileStatic} transformation.
 */
@GroovyASTTransformation(phase = CompilePhase.INSTRUCTION_SELECTION)
public class StaticCompileTransformation extends StaticTypesTransformation {

    private final StaticTypesWriterControllerFactoryImpl factory = new StaticTypesWriterControllerFactoryImpl();

    /**
     * Applies static type checking and rewrites the annotated class or method for static compilation.
     *
     * @param nodes the annotation node and the annotated target node
     * @param source the source unit being transformed
     */
    @Override
    public void visit(final ASTNode[] nodes, final SourceUnit source) {
        ASTNode target = nodes[1];
        if (Boolean.TRUE.equals(target.getNodeMetaData(StaticTypeCheckingVisitor.class))) {
            return;
        }
        Map<String,Expression> members = ((AnnotationNode) nodes[0]).getMembers();
        Expression extensions = members.get("extensions");
        StaticTypeCheckingVisitor visitor;
        if (target instanceof ClassNode classNode) {
            visitor = newVisitor(source, classNode);
            visitor.setCompilationUnit(compilationUnit);
            addEnclosingTypeCheckingExtensions(visitor, classNode);
            addTypeCheckingExtensions(visitor, extensions);
            classNode.putNodeMetaData(WriterControllerFactory.class, factory);
            classNode.putNodeMetaData(STATIC_COMPILE_NODE, !visitor.isSkipMode(classNode));
            visitor.initialize();
            visitor.visitClass(classNode);
        } else if (target instanceof MethodNode methodNode) {
            ClassNode declaringClass = methodNode.getDeclaringClass();
            visitor = newVisitor(source, declaringClass);
            visitor.setCompilationUnit(compilationUnit);
            addEnclosingTypeCheckingExtensions(visitor, methodNode);
            addTypeCheckingExtensions(visitor, extensions);
            methodNode.putNodeMetaData(STATIC_COMPILE_NODE, !visitor.isSkipMode(methodNode));
            if (declaringClass.getNodeMetaData(WriterControllerFactory.class) == null) {
                declaringClass.putNodeMetaData(WriterControllerFactory.class, factory);
            }
            visitor.setMethodsToBeVisited(Collections.singleton(methodNode));
            visitor.initialize();
            visitor.visitMethod(methodNode);
        } else {
            // GROOVY-12693: the annotation targets types, methods and constructors; any other
            // placement (local variable, field, parameter, loop statement) is reported by
            // ExtendedVerifier at class generation, so there is nothing to compile here
            return;
        }
        visitor.performSecondPass();
        StaticCompilationTransformer transformer = new StaticCompilationTransformer(source, visitor);
        if (target instanceof ClassNode classNode) {
            transformer.visitClass(classNode);
        } else if (target instanceof MethodNode methodNode) {
            transformer.visitMethod(methodNode);
            // GROOVY-12363: an anonymous inner class declared in this method is compiled
            // statically with it (StaticCompilationVisitor marks it from the enclosing
            // method), so its expressions need the same rewriting the class path applies
            // to inner classes; e.g. an operator call left as a BinaryExpression fails at
            // class generation in StaticTypesCallSiteWriter
            methodNode.getDeclaringClass().getInnerClasses().forEachRemaining(innerClass -> {
                if (innerClass.isAnonymous() && methodNode.equals(innerClass.getEnclosingMethod())
                        && StaticCompilationVisitor.isStaticallyCompiled(innerClass)) {
                    transformer.visitClass(innerClass);
                }
            });
        }
    }

    private void addEnclosingTypeCheckingExtensions(final StaticTypeCheckingVisitor visitor, final AnnotatedNode target) {
        if (visitor.isSkipMode(target)) return;
        List<Expression> inherited = new ArrayList<>();
        boolean inheritCompileStatic = true;
        for (AnnotatedNode current = enclosingNode(target); current != null; current = enclosingNode(current)) {
            if (hasSkipAnnotation(current, StaticCompilationVisitor.TYPECHECKED_CLASSNODE)) {
                break;
            }
            if (hasSkipAnnotation(current, StaticCompilationVisitor.COMPILESTATIC_CLASSNODE)) {
                inheritCompileStatic = false;
            }
            List<Expression> level = new ArrayList<>();
            collectExtensions(current, StaticCompilationVisitor.TYPECHECKED_CLASSNODE, level);
            if (inheritCompileStatic) {
                collectExtensions(current, StaticCompilationVisitor.COMPILESTATIC_CLASSNODE, level);
            }
            if (!level.isEmpty()) {
                inherited.addAll(0, level);
            }
        }
        for (Expression ext : inherited) {
            addTypeCheckingExtensions(visitor, ext);
        }
    }

    private static AnnotatedNode enclosingNode(final AnnotatedNode node) {
        if (node instanceof MethodNode methodNode) {
            return methodNode.getDeclaringClass();
        }
        if (node instanceof ClassNode classNode) {
            MethodNode enclosingMethod = classNode.getEnclosingMethod();
            return enclosingMethod != null ? enclosingMethod : classNode.getOuterClass();
        }
        return null;
    }

    private static boolean hasSkipAnnotation(final AnnotatedNode node, final ClassNode annotationType) {
        List<AnnotationNode> annotations = node.getAnnotations(annotationType);
        if (annotations == null) return false;
        for (AnnotationNode annotation : annotations) {
            if (isSkipAnnotation(annotation)) return true;
        }
        return false;
    }

    private static void collectExtensions(final AnnotatedNode node, final ClassNode annotationType, final List<Expression> out) {
        List<AnnotationNode> annotations = node.getAnnotations(annotationType);
        if (annotations == null) return;
        for (AnnotationNode annotation : annotations) {
            if (isSkipAnnotation(annotation)) continue;
            Expression extensions = annotation.getMember("extensions");
            if (extensions != null) {
                out.add(extensions);
            }
        }
    }

    private static boolean isSkipAnnotation(final AnnotationNode annotation) {
        Expression value = annotation.getMember("value");
        if (value instanceof ConstantExpression ce) {
            return ce.getValue() != null && TypeCheckingMode.SKIP.toString().equals(ce.getValue().toString());
        } else if (value instanceof PropertyExpression pe) {
            return TypeCheckingMode.SKIP.toString().equals(pe.getPropertyAsString());
        }
        return false;
    }

    /**
     * Creates the type checking visitor used by this transformation.
     *
     * @param unit the source unit being processed
     * @param node the class node that anchors the visit
     * @return the static compilation visitor for the class
     */
    @Override
    protected StaticTypeCheckingVisitor newVisitor(final SourceUnit unit, final ClassNode node) {
        return new StaticCompilationVisitor(unit, node);
    }
}
