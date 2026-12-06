/*
 * This file is adapted from the Antlr4 Java grammar which has the following license
 *
 *  Copyright (c) 2013 Terence Parr, Sam Harwell
 *  All rights reserved.
 *  [The "BSD licence"]
 *
 *    http://www.opensource.org/licenses/bsd-license.php
 *
 * Subsequent modifications by the Groovy community have been done under the Apache License v2:
 *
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

/**
 * The Groovy grammar is based on the optimized Java grammar:
 * https://github.com/antlr/grammars-v4/tree/master/java/java
 */
lexer grammar GroovyLexer;

options {
    superClass = AbstractLexer;
}

@header {
    import java.util.*;
    import java.util.function.Supplier;
    import static org.apache.groovy.parser.antlr4.SemanticPredicates.*;
}

@members {
    private boolean errorIgnored;
    private long tokenIndex;
    /** Previous default-channel token. {@link Token#INVALID_TYPE} at the start of an input. */
    private int  lastTokenType = Token.INVALID_TYPE;
    /**
     * Last default-channel token whose type is not {@code NL}.
     * Stays {@link Token#INVALID_TYPE} until one is seen. Not {@link Token#EOF}:
     * a negative index is rejected by the {@link #TOKEN_FLAGS} lookup helpers.
     */
    private int  lastRealTokenType = Token.INVALID_TYPE;
    /**
     * True after a member selector ({@code . ?. *. ??. .& :: @}) until the
     * name that follows it is emitted. Newlines and comments (both {@code NL})
     * do not clear it. Type arguments ({@code foo.<T>name}, including
     * qualified names inside them) stay inside this window.
     */
    private boolean pendingMemberName;
    /** True when {@link #lastRealTokenType} is that name. */
    private boolean lastRealIsMemberName;
    /**
     * True when a value was emitted immediately before {@link #lastRealTokenType}
     * (newlines ignored). Distinguishes infix {@code in} from the name {@code in}.
     */
    private boolean lastRealPrecededByValue;
    /** Nesting of {@code <...>} while {@link #pendingMemberName} is set. */
    private int memberTypeArgDepth;
    /**
     * Nesting of {@code ()}, {@code []}, and {@code {}} inside that
     * {@code <...>}. Comparisons there must not move {@link #memberTypeArgDepth}.
     */
    private int memberTypeArgGroupDepth;

    /**
     * When {@code false}, the {@code val} keyword is treated as a regular
     * identifier (lexed as Identifier, not VAL). This can be used as a porting
     * aid for migrating to Groovy 6 if affected by the known breaking edge cases.
     * Controlled by system property {@code groovy.val.enabled} (default: {@code true}).
     */
    private static final boolean VAL_ENABLED =
            Boolean.parseBoolean(System.getProperty("groovy.val.enabled", "true"));

    @Override
    public Token emit() {
        if (!VAL_ENABLED && VAL == _type) {
            _type = Identifier;
        }
        return super.emit();
    }

    /**
     * Record the index and token type of the current token while emitting tokens.
     */
    @Override
    public void emit(Token token) {
        this.tokenIndex++;

        int tokenType = token.getType();
        // EOF is negative. Recording it would index out of range on TOKEN_FLAGS.
        // setInputStream rewinds only through reset().
        if (Token.DEFAULT_CHANNEL == token.getChannel()) {
            if (tokenType >= 0) {
                if (NL != tokenType) {
                    this.noteRealToken(tokenType);
                }
                this.lastTokenType = tokenType;
            }
        } else if (RollBackOne == tokenType) {
            this.rollbackOneChar();
        }

        super.emit(token);
    }

    @Override
    public void reset() {
        super.reset();
        this.lastTokenType = Token.INVALID_TYPE;
        this.lastRealTokenType = Token.INVALID_TYPE;
        this.pendingMemberName = false;
        this.lastRealIsMemberName = false;
        this.lastRealPrecededByValue = false;
        this.memberTypeArgDepth = 0;
        this.memberTypeArgGroupDepth = 0;
        this.parenDepth = 0;
        this.parenBits = 0L;
        if (this.parenOverflowBits != null) {
            this.parenOverflowBits.clear();
        }
    }

    private static final byte FLAG_DIVISION_OPERAND = 1;
    private static final byte FLAG_STATEMENT_INTRODUCER = 1 << 1;
    private static final byte FLAG_MEMBER_SELECTOR = 1 << 2;
    private static final byte FLAG_IN_KEYWORD = 1 << 3;
    private static final byte FLAG_REAL_TOKEN_SPECIAL = FLAG_MEMBER_SELECTOR | FLAG_IN_KEYWORD;

    /**
     * Compact per-token-type bitmask table combining:
     * <ul>
     *   <li>{@link #FLAG_DIVISION_OPERAND}: tokens after which {@code /.../} is division
     *       ({@code a++ / b}, {@code list[i] / n}, {@code obj.class / 2});</li>
     *   <li>{@link #FLAG_STATEMENT_INTRODUCER}: keywords followed by an expression or statement
     *       ({@code return /a/}, {@code else /a/}) unless used as a member name;</li>
     *   <li>{@link #FLAG_MEMBER_SELECTOR}: {@code . ?. *. ??. .& :: @} where the following name is a member;</li>
     *   <li>{@link #FLAG_IN_KEYWORD}: {@code in} keyword requiring value-predecessor tracking.</li>
     * </ul>
     */
    private static final byte[] TOKEN_FLAGS = new byte[VOCABULARY.getMaxTokenType() + 1];
    static {
        int[] regexCheckTypes = {
            DEC,
            INC,
            THIS,
            RBRACE,
            RBRACK,
            RPAREN,
            GStringEnd,
            NullLiteral,
            StringLiteral,
            BooleanLiteral,
            IntegerLiteral,
            FloatingPointLiteral,
            Identifier, CapitalizedIdentifier,
            // Value-ending keywords. Not statement introducers, and not {@code in}
            // (infix {@code x in /a/} must stay a string). See isSlashyForbidden.
            AS, DEF, TRAIT, THREADSAFE, ASYNC,
            ABSTRACT, BREAK, CATCH, CLASS, CONST, CONTINUE, DEFAULT,
            BuiltInPrimitiveType,
            ENUM, EXTENDS, FINAL, FINALLY, FOR, GOTO, IF, IMPLEMENTS, IMPORT,
            INSTANCEOF, INTERFACE, MODULE, NATIVE, NEW, NON_SEALED, PACKAGE,
            PERMITS, PRIVATE, PROTECTED, PUBLIC, RECORD, SEALED, STATIC,
            STRICTFP, SUPER, SWITCH, SYNCHRONIZED, THROWS, TRANSIENT, TRY,
            VAL, VAR, VOID, VOLATILE, WHILE
        };
        int[] statementIntroducers = {
            ASSERT, AWAIT, CASE, DEFER, DO, ELSE, RETURN, THROW, YIELD
        };
        int[] memberSelectors = {
            DOT, SAFE_DOT, SPREAD_DOT, SAFE_CHAIN_DOT,
            METHOD_POINTER, METHOD_REFERENCE, AT
        };

        for (int t : regexCheckTypes) {
            TOKEN_FLAGS[t] |= FLAG_DIVISION_OPERAND;
        }
        for (int t : statementIntroducers) {
            TOKEN_FLAGS[t] |= FLAG_STATEMENT_INTRODUCER;
        }
        for (int t : memberSelectors) {
            TOKEN_FLAGS[t] |= FLAG_MEMBER_SELECTOR;
        }
        TOKEN_FLAGS[IN] |= FLAG_IN_KEYWORD;
    }

    /**
     * Remember whether {@code tokenType} is a member name, and (when {@code tokenType} is {@code in})
     * whether a value preceded it. {@code NL} is not passed here.
     */
    private void noteRealToken(final int tokenType) {
        if (!this.pendingMemberName
                && tokenType < TOKEN_FLAGS.length
                && (TOKEN_FLAGS[tokenType] & FLAG_REAL_TOKEN_SPECIAL) == 0) {
            this.lastRealIsMemberName = false;
        } else {
            this.noteSpecialRealToken(tokenType);
        }
        this.lastRealTokenType = tokenType;
    }

    private void noteSpecialRealToken(final int tokenType) {
        if (IN == tokenType) {
            // A member name is a value even when it is not an introducer (obj.in),
            // and so is a preceding in (in in /a/). yield, await, and defer are
            // not values: yield in / 2 stays division, so for (yield in /a/) is
            // not a slashy.
            this.lastRealPrecededByValue = isDivisionOperand(this.lastRealTokenType)
                    || this.lastRealIsMemberName
                    || IN == this.lastRealTokenType;
        }
        if (!this.pendingMemberName) {
            this.lastRealIsMemberName = false;
            if (isMemberSelector(tokenType)) {
                this.pendingMemberName = true;
            }
        } else if (this.memberTypeArgDepth > 0) {
            // foo.<a.b>name and foo.<Map<K, V>>name: dots and names inside
            // the arguments are not a new member selection.
            this.noteTypeArgumentToken(tokenType);
            this.lastRealIsMemberName = false;
        } else if (isMemberSelector(tokenType)) {
            this.lastRealIsMemberName = false;
            this.pendingMemberName = true;
        } else if (LT == tokenType) {
            this.lastRealIsMemberName = false;
            this.memberTypeArgDepth = 1;
            this.memberTypeArgGroupDepth = 0;
        } else {
            this.lastRealIsMemberName = true;
            this.pendingMemberName = false;
        }
    }

    /**
     * Track {@code <}/{@code >} that belong to the type argument. {@code >}
     * inside {@code ()}, {@code []}, or {@code {}} is a comparison or a shift
     * ({@code foo.<@Ann(x > 1) T>name}).
     */
    private void noteTypeArgumentToken(final int tokenType) {
        if (this.memberTypeArgGroupDepth > 0) {
            if (isTypeArgGroupOpen(tokenType)) {
                this.memberTypeArgGroupDepth++;
            } else if (isTypeArgGroupClose(tokenType)) {
                this.memberTypeArgGroupDepth--;
            }
            return;
        }
        if (isTypeArgGroupOpen(tokenType)) {
            this.memberTypeArgGroupDepth = 1;
            return;
        }
        if (LT == tokenType) {
            this.memberTypeArgDepth++;
        } else if (GT == tokenType) {
            this.memberTypeArgDepth--;
        }
    }

    private static boolean isTypeArgGroupOpen(final int tokenType) {
        return LPAREN == tokenType || LBRACK == tokenType || LBRACE == tokenType;
    }

    private static boolean isTypeArgGroupClose(final int tokenType) {
        return RPAREN == tokenType || RBRACK == tokenType || RBRACE == tokenType;
    }

    private boolean isRegexAllowed() {
        return !isSlashyForbidden(this.lastTokenType);
    }

    /**
     * A {@code /} that reaches EOF is an unclosed slashy string only when a
     * closed slashy would have been allowed there, looking through {@code NL}
     * to the last real token. {@code 9 \n / \n 3} and {@code obj.class \n / \n 2}
     * stay division; {@code s = /hello} and {@code return /hello} do not.
     * {@link Token#INVALID_TYPE} (no real token yet, including a leading newline)
     * is not an operand. {@code NL} itself still allows a closed slashy to
     * start the next line ({@code obj.return \n /a/}).
     */
    private boolean isUnclosedSlashy() {
        int decision = this.lastTokenType == NL ? this.lastRealTokenType : this.lastTokenType;
        return !isSlashyForbidden(decision);
    }

    /**
     * Whether {@code /} after {@code tokenType} is division.
     * {@code return /a/} is a string; {@code obj.return / 2} and {@code obj.class / 2}
     * are division; {@code x in /a/} is a string; {@code in / 2} is division.
     * Passing {@code NL} (not a real token) returns false so a closed slashy
     * may start a line.
     */
    private boolean isSlashyForbidden(final int tokenType) {
        if (isDivisionOperand(tokenType)) {
            return true;
        }
        // The decision token is not the one noteRealToken just described
        // (isRegexAllowed sees NL). Do not apply the member-name or {@code in} rule.
        if (tokenType != this.lastRealTokenType) {
            return false;
        }
        if (IN == tokenType) {
            return !this.lastRealPrecededByValue;
        }
        return this.lastRealIsMemberName && isStatementIntroducer(tokenType);
    }

    /** Bounds-checked lookup; {@link Token#EOF} (-1) is not a division operand. */
    private static boolean isDivisionOperand(final int tokenType) {
        return tokenType >= 0 && tokenType < TOKEN_FLAGS.length && (TOKEN_FLAGS[tokenType] & FLAG_DIVISION_OPERAND) != 0;
    }

    private static boolean isStatementIntroducer(final int tokenType) {
        return tokenType >= 0 && tokenType < TOKEN_FLAGS.length && (TOKEN_FLAGS[tokenType] & FLAG_STATEMENT_INTRODUCER) != 0;
    }

    private static boolean isMemberSelector(final int tokenType) {
        return tokenType >= 0 && tokenType < TOKEN_FLAGS.length && (TOKEN_FLAGS[tokenType] & FLAG_MEMBER_SELECTOR) != 0;
    }

    /**
     * just a hook, which will be overrided by GroovyLangLexer
     */
    protected void rollbackOneChar() {}

    protected void enterParenCallback(String text) {}

    protected void exitParenCallback(String text) {}

    /**
     * Compact bitset stack tracking whether newlines are ignored inside the enclosing
     * delimiter ({@code (} unless preceded by {@code try}, {@code [}, or {@code ?[},
     * vs {@code {} where newlines remain significant). Bit 0 is a permanent {@code 0}
     * sentinel for depth 0 (outside all delimiters), so {@link #isInsideParens()} needs
     * no separate empty check. Nesting depths 1..63 live inline in {@link #parenBits}
     * with zero heap allocation; deeper nesting spills lazily into {@link #parenOverflowBits}.
     */
    private long parenBits;
    private BitSet parenOverflowBits;
    private int parenDepth;

    private void recordParen(final boolean ignoreNewlines) {
        int depth = ++this.parenDepth;
        if (depth < Long.SIZE) {
            long mask = 1L << depth;
            if (ignoreNewlines) {
                this.parenBits |= mask;
            } else {
                this.parenBits &= ~mask;
            }
        } else {
            recordOverflowParen(depth - Long.SIZE, ignoreNewlines);
        }
    }

    private void recordOverflowParen(final int bitIndex, final boolean ignoreNewlines) {
        if (this.parenOverflowBits == null) {
            this.parenOverflowBits = new BitSet();
        }
        this.parenOverflowBits.set(bitIndex, ignoreNewlines);
    }

    private void enterParen(final String text, final boolean ignoreNewlines) {
        enterParenCallback(text);
        recordParen(ignoreNewlines);
    }

    private void exitParen(final String text) {
        exitParenCallback(text);
        int depth = this.parenDepth;
        if (depth > 0) {
            this.parenDepth = depth - 1;
        }
    }

    private boolean isInsideParens() {
        int depth = this.parenDepth;
        return depth < Long.SIZE
                ? (this.parenBits & (1L << depth)) != 0L
                : this.parenOverflowBits.get(depth - Long.SIZE);
    }

    private void ignoreTokenInsideParens() {
        if (!this.isInsideParens()) {
            return;
        }

        this.setChannel(Token.HIDDEN_CHANNEL);
    }

    private void ignoreMultiLineCommentConditionally() {
        if (!this.isInsideParens() && isFollowedByWhiteSpaces(_input)) {
            return;
        }

        this.setChannel(Token.HIDDEN_CHANNEL);
    }

    private boolean isNotDoubleQuotePair() {
        return _input.LA(1) != '"' || _input.LA(2) != '"';
    }

    private boolean isNotSingleQuotePair() {
        return _input.LA(1) != '\'' || _input.LA(2) != '\'';
    }

    private boolean isSlashyDollarStart() {
        return this.isRegexAllowed() && isFollowedByJavaLetterInGString(_input);
    }

    private boolean isNonAsciiUpperIdStart() {
        int c = _input.LA(-1);
        return isJavaIdentifierStartAndNotIdentifierIgnorable(c) && Character.isUpperCase(c);
    }

    private boolean isNonAsciiLowerIdStart() {
        int c = _input.LA(-1);
        return isJavaIdentifierStartAndNotIdentifierIgnorable(c) && !Character.isUpperCase(c);
    }

    private boolean isNonAsciiIdStart() {
        return isJavaIdentifierStartAndNotIdentifierIgnorable(_input.LA(-1));
    }

    private boolean isNonAsciiIdPart() {
        return isJavaIdentifierPartAndNotIdentifierIgnorable(_input.LA(-1));
    }

    private boolean isSupplementaryIdStart() {
        return Character.isJavaIdentifierStart(Character.toCodePoint((char) _input.LA(-2), (char) _input.LA(-1)));
    }

    private boolean isSupplementaryIdPart() {
        return Character.isJavaIdentifierPart(Character.toCodePoint((char) _input.LA(-2), (char) _input.LA(-1)));
    }

    @Override
    public int getSyntaxErrorSource() {
        return GroovySyntaxError.LEXER;
    }

    @Override
    public int getErrorLine() {
        return getLine();
    }

    @Override
    public int getErrorColumn() {
        return getCharPositionInLine() + 1;
    }

    @Override
    public int popMode() {
        try {
            return super.popMode();
        } catch (EmptyStackException ignore) { // raised when parens are unmatched: too many ), ], or }
        }

        return Integer.MIN_VALUE;
    }

    /**
     * Package-private constructor allowing subclasses (such as {@link GroovyLangLexer})
     * to install their own {@link LexerATNSimulator} without first allocating a throwaway
     * default simulator.
     */
    GroovyLexer(CharStream input, boolean initInterpreter) {
        super(input);
        if (initInterpreter) {
            _interp = new LexerATNSimulator(this, _ATN);
        }
        validateInputStream(_ATN, input);
    }

    private Supplier<String> commentTextSupplier;

    private void addComment(int type) {
        Supplier<String> supplier = this.commentTextSupplier;
        if (supplier == null) {
            supplier = () -> _input.getText(Interval.of(_tokenStartCharIndex, getCharIndex() - 1));
            this.commentTextSupplier = supplier;
        }
        handleComment(type, supplier);
    }

    protected void handleComment(int type, Supplier<String> textSupplier) {
    }

    private static boolean isJavaIdentifierStartAndNotIdentifierIgnorable(int codePoint) {
        return Character.isJavaIdentifierStart(codePoint) && !Character.isIdentifierIgnorable(codePoint);
    }

    private static boolean isJavaIdentifierPartAndNotIdentifierIgnorable(int codePoint) {
        return Character.isJavaIdentifierPart(codePoint) && !Character.isIdentifierIgnorable(codePoint);
    }

    /**
     * Code point just consumed. After a UTF-16 surrogate pair, {@code LA(-1)}
     * is the low surrogate and is never uppercase — {@code Character.isUpperCase}
     * must see the pair (GROOVY-12398).
     */
    private int lastConsumedCodePoint() {
        int c1 = _input.LA(-1);
        int c2 = _input.LA(-2);
        if (c1 >= Character.MIN_LOW_SURROGATE && c1 <= Character.MAX_LOW_SURROGATE
                && c2 >= Character.MIN_HIGH_SURROGATE && c2 <= Character.MAX_HIGH_SURROGATE) {
            return Character.toCodePoint((char) c2, (char) c1);
        }
        return c1;
    }

    private boolean isSupplementaryCapitalizedIdentifierStart() {
        int cp = lastConsumedCodePoint();
        return Character.isJavaIdentifierStart(cp) && Character.isUpperCase(cp);
    }

    private boolean isSupplementaryUncapitalizedIdentifierStart() {
        int cp = lastConsumedCodePoint();
        return Character.isJavaIdentifierStart(cp) && !Character.isUpperCase(cp);
    }

    public boolean isErrorIgnored() {
        return errorIgnored;
    }

    public void setErrorIgnored(boolean errorIgnored) {
        this.errorIgnored = errorIgnored;
    }
}


// §3.10.5 String Literals
// A quote that never closes matches nothing here, so it is UNEXPECTED_CHAR.
// requireUnexpectedCharacter maps that quote to "Unclosed string literal"
// unless the remainder is an illegal escape. `/` is also DIV, so an unclosed
// `/.../` cannot use that fall-through and is an EOF alternative of this rule.
// isUnclosedSlashy() is the first edge of that alternative, before any body
// character is read. `*` is safe because the follower is EOF, not `/`:
// `//` is not an empty slashy. EOF stays here so a second rule cannot
// swallow source after a real closer.
// An interpolated `/text $name` with no closing `/` is SlashyGStringBegin
// and a GString mode, not this alternative, so it does not say
// "Unclosed string literal". `$/` has no EOF alternative either:
// `($/2)` and `$/=` are division.
StringLiteral
    :   GStringQuotationMark  DqStringCharacter*  GStringQuotationMark
    |   SqStringQuotationMark  SqStringCharacter*  SqStringQuotationMark
    |   Slash SlashyFirstCharacter { this.isRegexAllowed() }?
            (   SlashyStringCharacter* Slash
            |   { this.isUnclosedSlashy() }? SlashyStringCharacter* EOF { requireUnclosedString(errorIgnored); }
            )

    |   TdqStringQuotationMark  TdqBody  TdqStringQuotationMark
            (   GStringQuotationMark { isNotDoubleQuotePair() }?
            |   '""' { _input.LA(1) != '"' }?
            )?
    |   TsqStringQuotationMark  TsqBody  TsqStringQuotationMark
            (   SqStringQuotationMark { isNotSingleQuotePair() }?
            |   '\'\'' { _input.LA(1) != '\'' }?
            )?
    // `$/` is also identifier `$` plus division. An EOF alternative here would
    // reject `($/2)` and `$/=`. Unclosed `$/...` stays a later error.
    |   DollarSlashyGStringQuotationMarkBegin  DollarSlashyStringCharacter+  DollarSlashyGStringQuotationMarkEnd
    ;

GStringBegin
    :   GStringQuotationMark DqStringCharacter* Dollar -> pushMode(DQ_GSTRING_MODE), pushMode(GSTRING_TYPE_SELECTOR_MODE)
    ;
TdqGStringBegin
    :   TdqStringQuotationMark   TdqBody (GStringQuotationMark GStringQuotationMark?)? Dollar -> type(GStringBegin), pushMode(TDQ_GSTRING_MODE), pushMode(GSTRING_TYPE_SELECTOR_MODE)
    ;
// No EOF alternative. A missing closer (`/hello $name`) stays in the GString
// modes and keeps that diagnostic; it is not "Unclosed string literal".
SlashyGStringBegin
    :   Slash
            (   Dollar { isSlashyDollarStart() }?
            |   SlashyFirstCharacter { this.isRegexAllowed() }? SlashyStringCharacter* Dollar { isFollowedByJavaLetterInGString(_input) }?
            ) -> type(GStringBegin), pushMode(SLASHY_GSTRING_MODE), pushMode(GSTRING_TYPE_SELECTOR_MODE)
    ;
DollarSlashyGStringBegin
    :   DollarSlashyGStringQuotationMarkBegin DollarSlashyStringCharacter* Dollar { isFollowedByJavaLetterInGString(_input) }? -> type(GStringBegin), pushMode(DOLLAR_SLASHY_GSTRING_MODE), pushMode(GSTRING_TYPE_SELECTOR_MODE)
    ;

mode DQ_GSTRING_MODE;
GStringEnd
    :   DqStringCharacter* GStringQuotationMark -> popMode
    ;
GStringPart
    :   DqStringCharacter* Dollar -> pushMode(GSTRING_TYPE_SELECTOR_MODE)
    ;
GStringCharacter
    :   DqStringCharacter+ -> more
    ;

mode TDQ_GSTRING_MODE;
TdqGStringEnd
    :   TdqBody TdqStringQuotationMark
            (   GStringQuotationMark { isNotDoubleQuotePair() }?
            |   '""' { _input.LA(1) != '"' }?
            )? -> type(GStringEnd), popMode
    ;
TdqGStringPart
    :   TdqBody (GStringQuotationMark GStringQuotationMark?)? Dollar -> type(GStringPart), pushMode(GSTRING_TYPE_SELECTOR_MODE)
    ;
TdqGStringCharacter
    :   (   (TdqNonQuote | GStringQuotationMark TdqNonQuote | '""' TdqNonQuote)+
        |   GStringQuotationMark GStringQuotationMark?
        ) -> more
    ;

mode SLASHY_GSTRING_MODE;
SlashyGStringEnd
    :   SlashyStringCharacter* Dollar? Slash -> type(GStringEnd), popMode
    ;
SlashyGStringPart
    :   SlashyStringCharacter* Dollar { isFollowedByJavaLetterInGString(_input) }? -> type(GStringPart), pushMode(GSTRING_TYPE_SELECTOR_MODE)
    ;
SlashyGStringCharacter
    :   SlashyStringCharacter+ -> more
    ;

mode DOLLAR_SLASHY_GSTRING_MODE;
DollarSlashyGStringEnd
    :   DollarSlashyStringCharacter* DollarSlashyGStringQuotationMarkEnd -> type(GStringEnd), popMode
    ;
DollarSlashyGStringPart
    :   DollarSlashyStringCharacter* Dollar { isFollowedByJavaLetterInGString(_input) }? -> type(GStringPart), pushMode(GSTRING_TYPE_SELECTOR_MODE)
    ;
DollarSlashyGStringCharacter
    :   DollarSlashyStringCharacter+ -> more
    ;

mode GSTRING_TYPE_SELECTOR_MODE;
GStringLBrace
    :   '{' { this.enterParen("{", false); } -> type(LBRACE), popMode, pushMode(DEFAULT_MODE)
    ;
GStringIdentifier
    :   IdentifierInGString -> type(Identifier), popMode, pushMode(GSTRING_PATH_MODE)
    ;


mode GSTRING_PATH_MODE;
GStringPathPart
    :   '.' IdentifierInGString
    ;
RollBackOne
    :   . {
            // a trick to handle GStrings followed by EOF properly
            int readChar = _input.LA(-1);
            if (EOF == _input.LA(1) && ('"' == readChar || '/' == readChar)) {
                setType(GStringEnd);
            } else {
                setChannel(HIDDEN);
            }
          } -> popMode
    ;


mode DEFAULT_MODE;
// character in the double quotation string. e.g. "a"
fragment
DqStringCharacter
    :   ~["\r\n\\$]
    |   EscapeSequence
    ;

// character in the single quotation string. e.g. 'a'
fragment
SqStringCharacter
    :   ~['\r\n\\]
    |   EscapeSequence
    ;

// non-quote body element in a triple double quotation string. e.g. """a"""
fragment TdqNonQuote
    :   ~["\\$]
    |   EscapeSequence
    ;

// predicate-free body of a triple double quotation string (allows 1 or 2 interior quotes)
fragment TdqBody
    :   (TdqNonQuote | GStringQuotationMark TdqNonQuote | '""' TdqNonQuote)*
    ;

// non-quote body element in a triple single quotation string. e.g. '''a'''
fragment TsqNonQuote
    :   ~['\\]
    |   EscapeSequence
    ;

// predicate-free body of a triple single quotation string (allows 1 or 2 interior quotes)
fragment TsqBody
    :   (TsqNonQuote | SqStringQuotationMark TsqNonQuote | '\'\'' TsqNonQuote)*
    ;

// first character after the opening `/` of a slashy string (excludes `*` so `/*` is pure-DFA)
fragment SlashyFirstCharacter
    :   SlashEscape
    |   Dollar { !isFollowedByJavaLetterInGString(_input) }?
    |   ~[/*$\u0000]
    ;

// character in the slashy string. e.g. /a/
fragment SlashyStringCharacter
    :   SlashEscape
    |   Dollar { !isFollowedByJavaLetterInGString(_input) }?
    |   ~[/$\u0000]
    ;

// character in the dollar slashy string. e.g. $/a/$
fragment DollarSlashyStringCharacter
    :   DollarDollarEscape
    |   DollarSlashDollarEscape { _input.LA(-4) != '$' }?
    |   DollarSlashEscape { _input.LA(1) != '$' }?
    |   Slash { _input.LA(1) != '$' }?
    |   Dollar { !isFollowedByJavaLetterInGString(_input) }?
    |   ~[/$\u0000]
    ;

// Groovy keywords
AS              : 'as';
DEF             : 'def';
IN              : 'in';
TRAIT           : 'trait';
THREADSAFE      : 'threadsafe'; // reserved keyword
ASYNC           : 'async';
AWAIT           : 'await';
DEFER           : 'defer';

// §3.9 Keywords
BuiltInPrimitiveType
    :   BOOLEAN
    |   CHAR
    |   BYTE
    |   SHORT
    |   INT
    |   LONG
    |   FLOAT
    |   DOUBLE
    ;

ABSTRACT      : 'abstract';
ASSERT        : 'assert';

fragment
BOOLEAN       : 'boolean';

BREAK         : 'break';

fragment
BYTE          : 'byte';

CASE          : 'case';
CATCH         : 'catch';

fragment
CHAR          : 'char';

CLASS         : 'class';
CONST         : 'const';
CONTINUE      : 'continue';
DEFAULT       : 'default';
DO            : 'do';

fragment
DOUBLE        : 'double';

ELSE          : 'else';
ENUM          : 'enum';
EXTENDS       : 'extends';
FINAL         : 'final';
FINALLY       : 'finally';

fragment
FLOAT         : 'float';

FOR           : 'for';
IF            : 'if';
GOTO          : 'goto';
IMPLEMENTS    : 'implements';
IMPORT        : 'import';
INSTANCEOF    : 'instanceof';
INTERFACE     : 'interface';

fragment
INT           : 'int';

fragment
LONG          : 'long';

MODULE        : 'module';
NATIVE        : 'native';
NEW           : 'new';
NON_SEALED    : 'non-sealed';
PACKAGE       : 'package';
PERMITS       : 'permits';
PRIVATE       : 'private';
PROTECTED     : 'protected';
PUBLIC        : 'public';
RECORD        : 'record';
RETURN        : 'return';
SEALED        : 'sealed';

fragment
SHORT         : 'short';

STATIC        : 'static';
STRICTFP      : 'strictfp';
SUPER         : 'super';
SWITCH        : 'switch';
SYNCHRONIZED  : 'synchronized';
THIS          : 'this';
THROW         : 'throw';
THROWS        : 'throws';
TRANSIENT     : 'transient';
TRY           : 'try';
VAL           : 'val';
VAR           : 'var';
VOID          : 'void';
VOLATILE      : 'volatile';
WHILE         : 'while';
YIELD         : 'yield';

// §3.10.1 Integer Literals
// Digit sequences use character classes (optimized Java grammar style) so the
// lexer DFA does not walk a chain of one-character fragment rules. The invalid
// octal alt validates once at the end rather than counting digits in an action
// loop, which would prevent DFA compilation of this token.

IntegerLiteral
    :   (   DecimalIntegerLiteral
        |   HexIntegerLiteral
        |   OctalIntegerLiteral
        |   BinaryIntegerLiteral
        ) (Underscore { require(errorIgnored, "Number ending with underscores is invalid", -1, false); })?

    // !!! Error Alternative !!!
    |   '0' [0-9]+ { requireInvalidOctal(errorIgnored); } IntegerTypeSuffix?
    ;

fragment
DecimalIntegerLiteral
    :   DecimalNumeral IntegerTypeSuffix?
    ;

fragment
HexIntegerLiteral
    :   HexNumeral IntegerTypeSuffix?
    ;

fragment
OctalIntegerLiteral
    :   OctalNumeral IntegerTypeSuffix?
    ;

fragment
BinaryIntegerLiteral
    :   BinaryNumeral IntegerTypeSuffix?
    ;

fragment
IntegerTypeSuffix
    :   [lLiIgG]
    ;

fragment
DecimalNumeral
    :   '0'
    |   [1-9] (Digits? | Underscores Digits)
    ;

fragment
Digits
    :   [0-9] ([0-9_]* [0-9])?
    ;

fragment
Underscores
    :   '_'+
    ;

fragment
Underscore
    :   '_'
    ;

fragment
HexNumeral
    :   '0' [xX] HexDigits
    ;

fragment
HexDigits
    :   HexDigit ([0-9a-fA-F_]* HexDigit)?
    ;

fragment
HexDigit
    :   [0-9a-fA-F]
    ;

fragment
OctalNumeral
    :   '0' '_'* OctalDigits
    ;

fragment
OctalDigits
    :   [0-7] ([0-7_]* [0-7])?
    ;

fragment
BinaryNumeral
    :   '0' [bB] BinaryDigits
    ;

fragment
BinaryDigits
    :   [01] ([01_]* [01])?
    ;

// §3.10.2 Floating-Point Literals

FloatingPointLiteral
    :   (   DecimalFloatingPointLiteral
        |   HexadecimalFloatingPointLiteral
        ) (Underscore { require(errorIgnored, "Number ending with underscores is invalid", -1, false); })?
    ;

fragment
DecimalFloatingPointLiteral
    :   Digits? '.' Digits ExponentPart? FloatTypeSuffix?
    |   Digits ExponentPart FloatTypeSuffix?
    |   Digits FloatTypeSuffix
    ;

fragment
ExponentPart
    :   [eE] [+\-]? Digits
    ;

fragment
FloatTypeSuffix
    :   [fFdDgG]
    ;

fragment
HexadecimalFloatingPointLiteral
    :   HexSignificand BinaryExponent FloatTypeSuffix?
    ;

fragment
HexSignificand
    :   HexNumeral '.'?
    |   '0' [xX] HexDigits? '.' HexDigits
    ;

fragment
BinaryExponent
    :   [pP] [+\-]? Digits
    ;

// §3.10.3 Boolean Literals

BooleanLiteral
    :   'true'
    |   'false'
    ;


// §3.10.6 Escape Sequences for Character and String Literals

fragment
EscapeSequence
    :   Backslash [btnfrs"'\\]
    |   OctalEscape
    |   UnicodeEscape
    |   DollarEscape
    |   LineEscape
    ;


fragment
OctalEscape
    :   Backslash [0-7]
    |   Backslash [0-7] [0-7]
    |   Backslash [0-3] [0-7] [0-7]
    ;

// Groovy allows 1 or more u's after the backslash
fragment
UnicodeEscape
    :   Backslash 'u' HexDigit HexDigit HexDigit HexDigit
    ;

// Groovy Escape Sequences

fragment
DollarEscape
    :   Backslash Dollar
    ;

fragment
LineEscape
    :   Backslash LineTerminator
    ;

fragment
LineTerminator
    :   '\r'? '\n' | '\r'
    ;

fragment
SlashEscape
    :   Backslash Slash
    ;

fragment
Backslash
    :   '\\'
    ;

fragment
Slash
    :   '/'
    ;

fragment
Dollar
    :   '$'
    ;

fragment
GStringQuotationMark
    :   '"'
    ;

fragment
SqStringQuotationMark
    :   '\''
    ;

fragment
TdqStringQuotationMark
    :   '"""'
    ;

fragment
TsqStringQuotationMark
    :   '\'\'\''
    ;

fragment
DollarSlashyGStringQuotationMarkBegin
    :   '$/'
    ;

fragment
DollarSlashyGStringQuotationMarkEnd
    :   '/$'
    ;

// escaped forward slash
fragment
DollarSlashEscape
    :   '$/'
    ;

// escaped dollar sign
fragment
DollarDollarEscape
    :   '$$'
    ;

// escaped dollar slashy string delimiter
fragment
DollarSlashDollarEscape
    :   '$/$'
    ;

// §3.10.7 The Null Literal
NullLiteral
    :   'null'
    ;

// Groovy Operators

RANGE_INCLUSIVE         : '..';
RANGE_EXCLUSIVE_LEFT    : '<..';
RANGE_EXCLUSIVE_RIGHT   : '..<';
RANGE_EXCLUSIVE_FULL    : '<..<';
SPREAD_DOT              : '*.';
SAFE_DOT                : '?.';
SAFE_INDEX              : '?[' { this.enterParen("?[", true); if (!this._modeStack.isEmpty()) this.pushMode(DEFAULT_MODE); };
SAFE_CHAIN_DOT          : '??.';
NULL_COALESCE           : '??';
ELVIS                   : '?:';
METHOD_POINTER          : '.&';
METHOD_REFERENCE        : '::';
REGEX_FIND              : '=~';
REGEX_MATCH             : '==~';
POWER                   : '**';
POWER_ASSIGN            : '**=';
SPACESHIP               : '<=>';
IDENTICAL               : '===';
IMPLIES                 : '==>';
NOT_IDENTICAL           : '!==';
ARROW                   : '->';

// !internalPromise will be parsed as !in ternalPromise, so semantic predicates are necessary
NOT_INSTANCEOF      : '!instanceof' { isFollowedByNotInstanceofDelimiter(_input) }?;
NOT_IN              : '!in'         { isFollowedByNotInDelimiter(_input) }?;


// §3.11 Separators

LPAREN          : '('  { this.enterParen("(", TRY != this.lastTokenType); if (!this._modeStack.isEmpty()) this.pushMode(DEFAULT_MODE); };
RPAREN          : ')'  { this.exitParen(")"); if (!this._modeStack.isEmpty()) this.popMode(); };

LBRACE          : '{'  { this.enterParen("{", false); if (!this._modeStack.isEmpty()) this.pushMode(DEFAULT_MODE); };
RBRACE          : '}'  { this.exitParen("}"); if (!this._modeStack.isEmpty()) this.popMode(); };

LBRACK          : '['  { this.enterParen("[", true); if (!this._modeStack.isEmpty()) this.pushMode(DEFAULT_MODE); };
RBRACK          : ']'  { this.exitParen("]"); if (!this._modeStack.isEmpty()) this.popMode(); };

SEMI            : ';';
COMMA           : ',';
DOT             : '.';

// §3.12 Operators

ASSIGN          : '=';
GT              : '>';
LT              : '<';
NOT             : '!';
BITNOT          : '~';
QUESTION        : '?';
COLON           : ':';
EQUAL           : '==';
LE              : '<=';
GE              : '>=';
NOTEQUAL        : '!=';
AND             : '&&';
OR              : '||';
INC             : '++';
DEC             : '--';
ADD             : '+';
SUB             : '-';
MUL             : '*';
DIV             : Slash { if (EOF == _input.LA(1) && this.isUnclosedSlashy()) { _type = StringLiteral; requireUnclosedString(errorIgnored); } };
BITAND          : '&';
BITOR           : '|';
XOR             : '^';
MOD             : '%';


ADD_ASSIGN      : '+=';
SUB_ASSIGN      : '-=';
MUL_ASSIGN      : '*=';
DIV_ASSIGN      : '/=';
AND_ASSIGN      : '&=';
OR_ASSIGN       : '|=';
XOR_ASSIGN      : '^=';
MOD_ASSIGN      : '%=';
LSHIFT_ASSIGN   : '<<=';
RSHIFT_ASSIGN   : '>>=';
URSHIFT_ASSIGN  : '>>>=';
ELVIS_ASSIGN    : '?=';
NULL_COALESCE_ASSIGN : '??=';


// §3.8 Identifiers (must appear after all keywords in the grammar)
// ASCII is a pure-DFA split ([A-Z] vs [a-z$_]) — no predicate on that hot path.
// BMP non-ASCII still uses LA(-1). Supplementary-plane letters must use the
// decoded code point: LA(-1) after a surrogate pair is the low surrogate,
// which is never uppercase, so the old isUpperCase(LA(-1)) test silently
// classified every supplementary identifier as Identifier (GROOVY-12398).
CapitalizedIdentifier
    :   [A-Z] JavaLetterOrDigit*
    |   ~[\u0000-\u007F\uD800-\uDBFF]
        { isNonAsciiUpperIdStart() }?
        JavaLetterOrDigit*
    |   [\uD800-\uDBFF] [\uDC00-\uDFFF]
        { isSupplementaryCapitalizedIdentifierStart() }?
        JavaLetterOrDigit*
    ;

Identifier
    :   [a-z$_] JavaLetterOrDigit*
    |   ~[\u0000-\u007F\uD800-\uDBFF]
        { isNonAsciiLowerIdStart() }?
        JavaLetterOrDigit*
    |   [\uD800-\uDBFF] [\uDC00-\uDFFF]
        { isSupplementaryUncapitalizedIdentifierStart() }?
        JavaLetterOrDigit*
    ;

fragment
IdentifierInGString
    :   JavaLetterInGString JavaLetterOrDigitInGString*
    ;

fragment
JavaLetter
    :   [a-zA-Z$_] // these are the "java letters" below 0x7F
    |   // covers all characters above 0x7F which are not a surrogate
        ~[\u0000-\u007F\uD800-\uDBFF]
        { isNonAsciiIdStart() }?
    |   // covers UTF-16 surrogate pairs encodings for U+10000 to U+10FFFF
        [\uD800-\uDBFF] [\uDC00-\uDFFF]
        { isSupplementaryIdStart() }?
    ;

fragment
JavaLetterInGString
    :   [a-zA-Z_] // ASCII Java letters excluding '$'
    |   ~[\u0000-\u007F\uD800-\uDBFF]
        { isNonAsciiIdStart() }?
    |   [\uD800-\uDBFF] [\uDC00-\uDFFF]
        { isSupplementaryIdStart() }?
    ;

fragment
JavaLetterOrDigit
    :   [a-zA-Z0-9$_] // these are the "java letters or digits" below 0x7F
    |   // covers all characters above 0x7F which are not a surrogate
        ~[\u0000-\u007F\uD800-\uDBFF]
        { isNonAsciiIdPart() }?
    |   // covers UTF-16 surrogate pairs encodings for U+10000 to U+10FFFF
        [\uD800-\uDBFF] [\uDC00-\uDFFF]
        { isSupplementaryIdPart() }?
    ;

fragment
JavaLetterOrDigitInGString
    :   [a-zA-Z0-9_] // ASCII Java letters or digits excluding '$'
    |   ~[\u0000-\u007F\uD800-\uDBFF]
        { isNonAsciiIdPart() }?
    |   [\uD800-\uDBFF] [\uDC00-\uDFFF]
        { isSupplementaryIdPart() }?
    ;

fragment
ShCommand
    :   ~[\r\n\uFFFF]*
    ;

//
// Additional symbols not defined in the lexical specification
//

AT : '@';
ELLIPSIS : '...';

//
// Whitespace, line escape and comments
//
WS  : ([ \t]+ | LineEscape+) -> skip
    ;

// Inside (...) and [...] but not {...}, ignore newlines.
NL  : LineTerminator   { ignoreTokenInsideParens(); }
    ;

// Multiple-line comments (including groovydoc comments).
// One outermost alt so `-> type(NL)` is legal. `.*?` then (`*/` | EOF) stops
// at the first closer; a *separate* lexer rule for unclosed comments would
// win by longest-match and swallow trailing source. javac reports
// "unclosed comment" at the opener; requireUnclosedComment keeps the caret there.
ML_COMMENT
    :   '/*' .*? ('*/' | EOF { requireUnclosedComment(errorIgnored); })
        { addComment(0); ignoreMultiLineCommentConditionally(); } -> type(NL)
    ;

// Single-line comments
SL_COMMENT
    :   '//' ~[\r\n\uFFFF]* { addComment(1); ignoreTokenInsideParens(); } -> type(NL)
    ;

// Script-header comments.
// The very first characters of the file may be "#!".  If so, ignore the first line.
SH_COMMENT
    :   '#!' { require(errorIgnored || 0 == this.tokenIndex, "Shebang comment should appear at the first line", -2, false); } ShCommand (LineTerminator '#!' ShCommand)* -> skip
    ;

// Unexpected characters (and unclosed quotes / illegal string escapes).
// Display goes through AbstractLexer#getCharErrorDisplay. An unexpected
// quote is an unclosed string unless a scan-ahead finds an illegal escape
// in an otherwise closed literal (e.g. "C:\Users\me").
UNEXPECTED_CHAR
    :   . { requireUnexpectedCharacter(errorIgnored); }
    ;
