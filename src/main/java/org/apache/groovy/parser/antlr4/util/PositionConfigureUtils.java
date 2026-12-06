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
package org.apache.groovy.parser.antlr4.util;

import groovy.lang.Tuple2;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.TerminalNode;
import org.apache.groovy.parser.antlr4.GroovyParser;
import org.codehaus.groovy.ast.ASTNode;

import static groovy.lang.Tuple.tuple;

/**
 * Utilities for configuring AST source positions.
 * <p>
 * Line and column numbers are 1-based; the end column is exclusive.
 * {@code -1} means the node is synthetic or generated and has no span in
 * the source. Authored nodes should be stamped through these helpers so
 * tooling can tell them apart ({@code lineNumber > 0}).
 */
public class PositionConfigureUtils {
    /**
     * Sets location(lineNumber, colNumber, lastLineNumber, lastColumnNumber) for node using standard context information.
     * Note: this method is implemented to be closed over ASTNode. It returns same node as it received in arguments.
     *
     * @param astNode Node to be modified.
     * @param ctx     Context from which information is obtained.
     * @return Modified astNode.
     */
    public static <T extends ASTNode> T configureAST(T astNode, GroovyParser.GroovyParserRuleContext ctx) {
        Token start = ctx.getStart();
        Token stop = ctx.getStop();

        astNode.setLineNumber(start.getLine());
        astNode.setColumnNumber(start.getCharPositionInLine() + 1);

        configureEndPosition(astNode, stop);

        return astNode;
    }

    /**
     * Returns the exclusive end line and column of {@code token}.
     * Lines are 1-based. A null token text is zero-width: the end is the token's
     * line and its 1-based start column. Line terminators follow Groovy's
     * {@code LineTerminator} rule: {@code \r\n}, {@code \n}, or a standalone
     * {@code \r} not followed by {@code \n}. With no line terminator, the column
     * is {@code charPositionInLine + 1} plus the text's code-point count. With
     * line terminators, the line advances by that count and the column is the
     * code-point count from the last terminator character, inclusive, through the
     * end of the text.
     *
     * @param token the token whose end is measured; a null text is tolerated, a null token is not
     * @return end line in {@code v1} and exclusive end column in {@code v2}
     */
    public static Tuple2<Integer, Integer> endPosition(Token token) {
        long packed = computeEndPosition(token);
        return tuple((int) (packed >>> 32), (int) packed);
    }

    /**
     * Computes end line (high 32 bits) and exclusive end column (low 32 bits) without
     * allocating {@code Tuple2} or boxed integers. Line terminators are {@code \r\n},
     * {@code \n}, and standalone {@code \r}; code-point widths delegate to
     * {@link String#codePointCount(int, int)}.
     */
    private static long computeEndPosition(final Token token) {
        String stopText = token.getText();
        // ANTLR EOF / unset tokens often have null text; treat as zero-width
        if (stopText == null) {
            return packPosition(token.getLine(), token.getCharPositionInLine() + 1);
        }
        int len = stopText.length();
        int newLineCnt = 0;
        int lastNewLineIdx = -1;
        for (int i = 0; i < len; i++) {
            char c = stopText.charAt(i);
            if (c == '\n' || (c == '\r' && (i + 1 >= len || stopText.charAt(i + 1) != '\n'))) {
                newLineCnt++;
                lastNewLineIdx = i;
            }
        }
        if (newLineCnt == 0) {
            // column numbers are code-point based (the lexer reads a CodePointCharStream), so
            // measure the token text in code points too -- otherwise supplementary characters
            // (e.g. emoji) make lastColumnNumber over-count by one UTF-16 unit each (GROOVY-12085)
            return packPosition(token.getLine(), token.getCharPositionInLine() + 1 + stopText.codePointCount(0, len));
        }
        // e.g. GStringEnd / multiline literal contains line terminators (\n, \r\n, or lone \r);
        // measure the trailing line in code points from the last terminator char inclusive (GROOVY-12085)
        return packPosition(token.getLine() + newLineCnt, stopText.codePointCount(lastNewLineIdx, len));
    }

    private static long packPosition(final int line, final int column) {
        return ((long) line << 32) | (column & 0xFFFFFFFFL);
    }

    /**
     * Copies the position of {@code terminalNode}'s symbol onto {@code astNode}.
     * This is {@link #configureAST(ASTNode, Token)} and does not advance the end
     * line when the token text contains newlines.
     *
     * @param <T> the node type, returned as the same instance
     * @param astNode the node whose positions are overwritten
     * @param terminalNode the terminal whose symbol supplies the token
     * @return {@code astNode}
     */
    public static <T extends ASTNode> T configureAST(T astNode, TerminalNode terminalNode) {
        return configureAST(astNode, terminalNode.getSymbol());
    }

    /**
     * Sets the start and end of {@code astNode} from a single token.
     * The start column is {@code charPositionInLine + 1}. The end line stays the
     * token's line even when the text contains newlines. The end column is that
     * start column plus the text's code-point count, or the start column when the
     * text is null. The same node is returned.
     *
     * @param <T> the node type, returned as the same instance
     * @param astNode the node whose positions are overwritten
     * @param token the token that supplies every coordinate
     * @return {@code astNode}
     */
    public static <T extends ASTNode> T configureAST(T astNode, Token token) {
        astNode.setLineNumber(token.getLine());
        astNode.setColumnNumber(token.getCharPositionInLine() + 1);
        astNode.setLastLineNumber(token.getLine());
        // measure the token text in code points to keep lastColumnNumber code-point based (GROOVY-12085)
        String text = token.getText();
        int extra = text == null ? 0 : text.codePointCount(0, text.length());
        astNode.setLastColumnNumber(token.getCharPositionInLine() + 1 + extra);

        return astNode;
    }

    /**
     * Copies line, column, last line, and last column from {@code source} onto
     * {@code astNode}, including a {@code -1} that marks a missing position.
     * The same node is returned.
     *
     * @param <T> the node type, returned as the same instance
     * @param astNode the node whose positions are overwritten
     * @param source the node whose four position fields are copied
     * @return {@code astNode}
     */
    public static <T extends ASTNode> T configureAST(T astNode, ASTNode source) {
        astNode.setLineNumber(source.getLineNumber());
        astNode.setColumnNumber(source.getColumnNumber());
        astNode.setLastLineNumber(source.getLastLineNumber());
        astNode.setLastColumnNumber(source.getLastColumnNumber());

        return astNode;
    }

    /**
     * Sets the start from {@code ctx} and the end from {@code initialStop}
     * when that node has an authored end position. Otherwise the end comes
     * from {@code ctx}'s stop token.
     * <p>
     * Groovy truth is non-null, so a synthetic {@code ConstantExpression}
     * (default {@code -1} coordinates) must not be treated as a stop: it
     * would wipe the parent's end. The same applies to
     * {@code EmptyExpression.INSTANCE}.
     *
     * @param astNode     node to modify
     * @param ctx         parse context supplying the start (and fallback end)
     * @param initialStop authored initializer whose end should be used, or
     *                    {@code null}/unpositioned to use {@code ctx}'s stop
     * @return {@code astNode}
     */
    public static <T extends ASTNode> T configureAST(T astNode, GroovyParser.GroovyParserRuleContext ctx, ASTNode initialStop) {
        Token start = ctx.getStart();
        astNode.setLineNumber(start.getLine());
        astNode.setColumnNumber(start.getCharPositionInLine() + 1);

        if (hasEndPosition(initialStop)) {
            astNode.setLastLineNumber(initialStop.getLastLineNumber());
            astNode.setLastColumnNumber(initialStop.getLastColumnNumber());
        } else {
            Token stop = ctx.getStop();
            configureEndPosition(astNode, stop);
        }

        return astNode;
    }

    /**
     * Sets the last line and last column of {@code astNode} from {@link #endPosition(Token)}.
     * The start line and start column are left unchanged.
     *
     * @param <T> the node type
     * @param astNode the node whose end position is overwritten
     * @param token the token measured by {@link #endPosition(Token)}
     */
    public static <T extends ASTNode> void configureEndPosition(T astNode, Token token) {
        long packed = computeEndPosition(token);
        astNode.setLastLineNumber((int) (packed >>> 32));
        astNode.setLastColumnNumber((int) packed);
    }

    /**
     * Sets the start from {@code start} and the end from {@code stop} when
     * that node has an authored end position. Otherwise the end is copied
     * from {@code start}. See {@link #configureAST(ASTNode, GroovyParser.GroovyParserRuleContext, ASTNode)}.
     *
     * @param astNode node to modify
     * @param start   node supplying the start (and fallback end)
     * @param stop    authored node whose end should be used, or
     *                {@code null}/unpositioned to use {@code start}'s end
     * @return {@code astNode}
     */
    public static <T extends ASTNode> T configureAST(T astNode, ASTNode start, ASTNode stop) {
        astNode.setLineNumber(start.getLineNumber());
        astNode.setColumnNumber(start.getColumnNumber());

        if (hasEndPosition(stop)) {
            astNode.setLastLineNumber(stop.getLastLineNumber());
            astNode.setLastColumnNumber(stop.getLastColumnNumber());
        } else {
            astNode.setLastLineNumber(start.getLastLineNumber());
            astNode.setLastColumnNumber(start.getLastColumnNumber());
        }

        return astNode;
    }

    /**
     * {@link ASTNode} defaults to {@code -1}; line numbers are 1-based, so a
     * last line of {@code 0} is also treated as missing.
     */
    private static boolean hasEndPosition(final ASTNode node) {
        return node != null && node.getLastLineNumber() > 0;
    }
}
