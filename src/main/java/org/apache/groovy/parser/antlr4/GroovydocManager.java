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
package org.apache.groovy.parser.antlr4;

import groovy.lang.Groovydoc;
import groovy.lang.groovydoc.GroovydocHolder;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;
import org.codehaus.groovy.GroovyBugError;
import org.codehaus.groovy.ast.ASTNode;
import org.codehaus.groovy.ast.AnnotatedNode;
import org.codehaus.groovy.ast.AnnotationNode;
import org.codehaus.groovy.ast.ClassHelper;
import org.codehaus.groovy.ast.expr.ConstantExpression;

import java.util.List;

/**
 * A utilities for managing groovydoc, e.g.
 * 1) extracting groovydoc from groovy AST;
 * 2) TODO extracting tags from groovydoc;
 * 3) attach groovydoc to AST node as metadata
 */
public class GroovydocManager {

    /**
     * Metadata key for the doc comment stored on a node. Same string as
     * {@code GroovydocHolder.DOC_COMMENT}.
     */
    public static final String DOC_COMMENT = GroovydocHolder.DOC_COMMENT;
    private static final String GROOVYDOC_PREFIX = "/**";
    private static final String RUNTIME_GROOVYDOC_PREFIX = GROOVYDOC_PREFIX + "@";
    private static final String VALUE = "value";
    private final boolean groovydocEnabled, runtimeGroovydocEnabled;

    /**
     * Stores which groovydoc attachments are active. When
     * {@code groovydocEnabled} is true, a doc comment is stored as node
     * metadata. When {@code runtimeGroovydocEnabled} is true, a comment
     * that begins with the runtime prefix (a block-comment opener plus
     * {@code @}) is also attached as a {@code Groovydoc} annotation.
     *
     * @param groovydocEnabled whether to keep the comment as node metadata
     * @param runtimeGroovydocEnabled whether to attach a runtime
     *        {@code Groovydoc} annotation
     */
    public GroovydocManager(final boolean groovydocEnabled, final boolean runtimeGroovydocEnabled) {
        this.groovydocEnabled = groovydocEnabled;
        this.runtimeGroovydocEnabled = runtimeGroovydocEnabled;
    }

    /**
     * Attach doc comment to member node as meta data
     *
     */
    public void handle(ASTNode node, GroovyParser.GroovyParserRuleContext ctx) {
        if (!(groovydocEnabled || runtimeGroovydocEnabled)) {
            return;
        }

        if (node == null || ctx == null) {
            return;
        }

        String docCommentNodeText = this.findDocCommentByNode(ctx);
        if (null == docCommentNodeText) {
            return;
        }

        attachDocCommentAsMetaData(node, docCommentNodeText);
        attachGroovydocAnnotation(node, docCommentNodeText);
    }

    /*
     * Attach doc comment to member node as meta data
     */
    private void attachDocCommentAsMetaData(ASTNode node, String docCommentNodeText) {
        if (!groovydocEnabled) {
            return;
        }

        if (!(node instanceof GroovydocHolder)) {
            return;
        }

        node.putNodeMetaData(DOC_COMMENT, new groovy.lang.groovydoc.Groovydoc(docCommentNodeText, (GroovydocHolder) node));
    }

    /*
     * Attach Groovydoc annotation to the target element
     */
    private void attachGroovydocAnnotation(ASTNode node, String docCommentNodeText) {
        if (!runtimeGroovydocEnabled) {
            return;
        }

        if (!(node instanceof AnnotatedNode annotatedNode)) {
            return;
        }

        if (!docCommentNodeText.startsWith(RUNTIME_GROOVYDOC_PREFIX)) {
            return;
        }

        AnnotationNode annotationNode = new AnnotationNode(ClassHelper.make(Groovydoc.class));
        annotationNode.addMember(VALUE, new ConstantExpression(docCommentNodeText));
        annotatedNode.addAnnotation(annotationNode);
    }

    private String findDocCommentByNode(ParserRuleContext node) {
        if (node == null || node instanceof GroovyParser.ClassBodyContext) {
            return null;
        }

        ParserRuleContext parentContext = node.getParent();
        if (parentContext == null) {
            return null;
        }

        List<ParseTree> children = parentContext.children;
        int nodeIndex = children != null ? children.indexOf(node) : -1;
        if (nodeIndex < 0) {
            throw new GroovyBugError("node can not be found: " + node.getText()); // The exception should never be thrown!
        }

        // Walk backward from node so only immediately preceding separator/comment
        // siblings are inspected instead of re-scanning all earlier declarations.
        Class<?> nodeClass = node.getClass();
        boolean blockedByNonDocComment = false;
        for (int i = nodeIndex - 1; i >= 0; i--) {
            ParseTree child = children.get(i);
            if (nodeClass == child.getClass()) { // e.g. ClassBodyDeclarationContext == ClassBodyDeclarationContext
                return null;
            }
            if (blockedByNonDocComment) {
                continue;
            }
            String comment = lastNonWhitespaceNlText(child);
            if (comment != null) {
                if (comment.startsWith(GROOVYDOC_PREFIX)) {
                    return comment;
                }
                blockedByNonDocComment = true;
            }
        }

        // No doc comment found and no earlier sibling of the same type: check parent.
        return findDocCommentByNode(parentContext);
    }

    // Doc comments are lexed as NL. After inlining `nls : NL*`, those tokens are
    // direct children; `sep` still wraps mixed NL / SEMI children.
    private static String lastNonWhitespaceNlText(final ParseTree child) {
        if (child instanceof GroovyParser.SepContext sepContext) {
            List<ParseTree> sepChildren = sepContext.children;
            if (sepChildren != null) {
                for (int i = sepChildren.size() - 1; i >= 0; i--) {
                    String text = nonWhitespaceNlText(sepChildren.get(i));
                    if (text != null) {
                        return text;
                    }
                }
            }
            return null;
        }
        return nonWhitespaceNlText(child);
    }

    private static String nonWhitespaceNlText(final ParseTree tree) {
        if (tree instanceof TerminalNode terminal && terminal.getSymbol().getType() == GroovyParser.NL) {
            String text = terminal.getText();
            if (text != null && (text.isEmpty() || !text.isBlank())) {
                return text;
            }
        }
        return null;
    }
}
