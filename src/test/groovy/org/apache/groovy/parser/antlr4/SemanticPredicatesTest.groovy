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
package org.apache.groovy.parser.antlr4

import org.antlr.v4.runtime.CharStream
import org.antlr.v4.runtime.CharStreams
import org.antlr.v4.runtime.CommonToken
import org.antlr.v4.runtime.CommonTokenStream
import org.antlr.v4.runtime.ListTokenSource
import org.antlr.v4.runtime.Token
import org.antlr.v4.runtime.TokenStream
import org.antlr.v4.runtime.atn.LL1Analyzer
import org.antlr.v4.runtime.atn.PredictionContext
import org.junit.jupiter.api.Test

final class SemanticPredicatesTest {

    @Test
    void 'following arguments or closure detects postfix argument tails'() {
        assert SemanticPredicates.isFollowingArgumentsOrClosure(parseExpression('call()'))
        assert SemanticPredicates.isFollowingArgumentsOrClosure(parseExpression('call { 1 }'))
        assert !SemanticPredicates.isFollowingArgumentsOrClosure(parseExpression('call'))
        assert !SemanticPredicates.isFollowingArgumentsOrClosure(parseExpression('call[0]'))
    }

    @Test
    void 'invalid method declaration only rejects call-like script statements'() {
        assert SemanticPredicates.isInvalidMethodDeclaration(tokens('foo()'))
        assert SemanticPredicates.isInvalidMethodDeclaration(tokens('Foo()'))
        assert SemanticPredicates.isInvalidMethodDeclaration(tokens('"foo"()'))
        assert SemanticPredicates.isInvalidMethodDeclaration(tokens('yield()'))

        assert !SemanticPredicates.isInvalidMethodDeclaration(tokens('int foo() {}'))
        assert !SemanticPredicates.isInvalidMethodDeclaration(tokens('foo + 1'))
    }

    @Test
    void 'invalid local variable declaration distinguishes declarations calls and annotated loops'() {
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('String name'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('java.lang.String name'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('java.util.List<String> names'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('@Deprecated String name'))

        assert SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('foo bar'))
        assert SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('foo.bar baz'))
        assert SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('@Deprecated for (item in items) { }'))
    }

    @Test
    void 'annotated loop statement skips qualified annotations and nested arguments'() {
        assert SemanticPredicates.isAnnotatedLoopStatement(tokens('@java.lang.Deprecated while (flag) { break }'))
        assert SemanticPredicates.isAnnotatedLoopStatement(tokens('@Anno(value = ((1 + 2))) do { work() } while (ready)'))
        assert !SemanticPredicates.isAnnotatedLoopStatement(tokens('@java.lang.Deprecated String name'))
    }

    @Test
    void 'identifier assign distinguishes named annotation pairs from single values'() {
        assert SemanticPredicates.isIdentifierAssign(tokens('a = 1'))
        assert SemanticPredicates.isIdentifierAssign(tokens('value = 1'))
        assert SemanticPredicates.isIdentifierAssign(tokens('class = 1'))
        assert !SemanticPredicates.isIdentifierAssign(tokens('1'))
        assert !SemanticPredicates.isIdentifierAssign(tokens('a + 1'))
        assert !SemanticPredicates.isIdentifierAssign(tokens('a'))
        assert !SemanticPredicates.isIdentifierAssign(tokens('[1]'))
        assert !SemanticPredicates.isIdentifierAssign(tokens('@Bar'))
        assert !SemanticPredicates.isIdentifierAssign(tokens(''))
        assert !SemanticPredicates.isIdentifierAssign(tokens('(a = 1)'))
    }

    @Test
    void 'identifier assign accepts every elementValuePairName token'() {
        // identifier extras + keywords, including MODULE which is not in keywords.
        [
                'a', 'Foo', 'as', 'async', 'await', 'defer', 'in', 'module', 'permits',
                'record', 'sealed', 'trait', 'val', 'var', 'yield',
                'abstract', 'assert', 'break', 'case', 'catch', 'class', 'const',
                'continue', 'def', 'default', 'do', 'else', 'enum', 'extends', 'final',
                'finally', 'for', 'goto', 'if', 'implements', 'import', 'instanceof',
                'interface', 'native', 'new', 'non-sealed', 'package', 'return',
                'static', 'strictfp', 'super', 'switch', 'synchronized', 'this',
                'throw', 'throws', 'transient', 'threadsafe', 'try', 'volatile',
                'while', 'null', 'true', 'false', 'int', 'void', 'public', 'protected',
                'private'
        ].each { name ->
            assert SemanticPredicates.isIdentifierAssign(tokens("${name} = 1")):
                    "expected ${name} = 1 to be a named annotation pair"
        }
    }

    @Test
    void 'identifier assign FIRST is taken from the elementValuePairName ATN'() {
        def atn = GroovyParser._ATN
        def look = new LL1Analyzer(atn).LOOK(
                atn.ruleToStartState[GroovyParser.RULE_elementValuePairName],
                PredictionContext.EMPTY_LOCAL)
        assert look.contains(GroovyParser.MODULE): 'MODULE is in identifier, not keywords'
        assert look.contains(GroovyParser.Identifier)
        assert look.contains(GroovyParser.CapitalizedIdentifier)
        assert look.contains(GroovyParser.CLASS)
        assert look.contains(GroovyParser.BuiltInPrimitiveType)
        assert !look.contains(GroovyParser.ASSIGN)
        assert !look.contains(GroovyParser.IntegerLiteral)
        assert !look.contains(Token.EOF)
    }

    @Test
    void 'followed by java letter in GString is a char-class check'() {
        assert SemanticPredicates.isFollowedByJavaLetterInGString(CharStreams.fromString('name'))
        assert SemanticPredicates.isFollowedByJavaLetterInGString(CharStreams.fromString('{x}'))
        assert SemanticPredicates.isFollowedByJavaLetterInGString(CharStreams.fromString('_x'))
        assert SemanticPredicates.isFollowedByJavaLetterInGString(CharStreams.fromString('Ä'))
        assert SemanticPredicates.isFollowedByJavaLetterInGString(CharStreams.fromString('\uD801\uDC28')) // Deseret small
        assert !SemanticPredicates.isFollowedByJavaLetterInGString(CharStreams.fromString('$x'))
        assert !SemanticPredicates.isFollowedByJavaLetterInGString(CharStreams.fromString('1x'))
        assert !SemanticPredicates.isFollowedByJavaLetterInGString(CharStreams.fromString(''))
        assert !SemanticPredicates.isFollowedByJavaLetterInGString(CharStreams.fromString(' '))
        assert !SemanticPredicates.isFollowedByJavaLetterInGString(CharStreams.fromString('\uDC00')) // lone low surrogate
        assert !SemanticPredicates.isFollowedByJavaLetterInGString(CharStreams.fromString('\uD801')) // high surrogate at EOF
    }

    @Test
    void 'followed by whitespaces ignores only ASCII horizontal whitespace'() {
        assert SemanticPredicates.isFollowedByWhiteSpaces(CharStreams.fromString(''))
        assert SemanticPredicates.isFollowedByWhiteSpaces(CharStreams.fromString(' \t\f'))
        assert SemanticPredicates.isFollowedByWhiteSpaces(CharStreams.fromString('\u000B'))
        assert SemanticPredicates.isFollowedByWhiteSpaces(CharStreams.fromString('  \ncode'))
        assert !SemanticPredicates.isFollowedByWhiteSpaces(CharStreams.fromString(' x'))
        assert !SemanticPredicates.isFollowedByWhiteSpaces(CharStreams.fromString('\u00A0'))
    }

    @Test
    void 'followed by matches any listed character'() {
        def cs = CharStreams.fromString('[x]')
        assert SemanticPredicates.isFollowedBy(cs, ' ' as char, '\t' as char, '[' as char)
        assert !SemanticPredicates.isFollowedBy(cs, ' ' as char, '\t' as char, '(' as char)
        assert !SemanticPredicates.isFollowedBy(CharStreams.fromString(''), 'a' as char)
    }

    @Test
    void 'following arguments or closure is false for non-postfix expressions'() {
        assert !SemanticPredicates.isFollowingArgumentsOrClosure(parseExpression('1 + 2'))
    }

    @Test
    void 'invalid local variable declaration uses the identifier code point'() {
        // supplementary uppercase: typed declaration, not a command
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('\uD801\uDC00 x = 1'))
        // supplementary lowercase: command expression
        assert SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('\uD801\uDC28 x'))
    }

    @Test
    void 'named and single-element annotations still parse'() {
        ['@Foo class C {}',
         '@Foo() class C {}',
         '@Foo(1) class C {}',
         '@Foo(a = 1) class C {}',
         '@Foo(value = 1, other = 2) class C {}',
         '@Foo(a + 1) class C {}',
         '@Foo(class = 1) class C {}',
         '@Foo(module = 1) class C {}',
         '@Foo(non-sealed = 1) class C {}',
         '@Foo(int = 1) class C {}',
         '@Foo([1, 2]) class C {}',
         '@Foo(@Bar) class C {}',
         '@Foo(null) class C {}'
        ].each { src ->
            GroovyLangParser p = parser(src)
            assert p.compilationUnit() != null
            assert 0 == p.numberOfSyntaxErrors: "Failed to parse `${src}`"
        }
    }

    @Test
    void 'not-in and not-instanceof delimiter predicates match exact character sets'() {
        [' ', '\t', '\r', '\n'].each { ch ->
            assert SemanticPredicates.isFollowedByNotInstanceofDelimiter(CharStreams.fromString(ch + 'x'))
            assert SemanticPredicates.isFollowedByNotInDelimiter(CharStreams.fromString(ch + 'x'))
        }
        ['[', '(', '{'].each { ch ->
            assert !SemanticPredicates.isFollowedByNotInstanceofDelimiter(CharStreams.fromString(ch + 'x'))
            assert SemanticPredicates.isFollowedByNotInDelimiter(CharStreams.fromString(ch + 'x'))
        }
        ['a', '1', '', ']'].each { s ->
            assert !SemanticPredicates.isFollowedByNotInstanceofDelimiter(CharStreams.fromString(s))
            assert !SemanticPredicates.isFollowedByNotInDelimiter(CharStreams.fromString(s))
        }
    }

    @Test
    void 'named arg and named property arg predicates distinguish labels from expressions'() {
        assert SemanticPredicates.isNamedArg(tokens('a: 1'))
        assert SemanticPredicates.isNamedArg(tokens('class: 1'))
        assert SemanticPredicates.isNamedArg(tokens('"a": 1'))
        assert SemanticPredicates.isNamedArg(tokens('*: m'))
        assert SemanticPredicates.isNamedArg(tokens('"a$b": 1'))
        assert SemanticPredicates.isNamedArg(tokens('"a${"${b}"}": 1'))

        assert !SemanticPredicates.isNamedArg(tokens('a + 1'))
        assert !SemanticPredicates.isNamedArg(tokens('"a$b" + 1'))
        assert !SemanticPredicates.isNamedArg(tokens('(a): 1'))
        assert !SemanticPredicates.isNamedArg(tokens('[a]: 1'))
        assert !SemanticPredicates.isNamedArg(tokens('+'))
        assert !SemanticPredicates.isNamedArg(tokens(''))

        assert SemanticPredicates.isNamedPropertyArg(tokens('a: 1'))
        assert SemanticPredicates.isNamedPropertyArg(tokens('*: m'))
        assert SemanticPredicates.isNamedPropertyArg(tokens('"a$b": 1'))
        assert SemanticPredicates.isNamedPropertyArg(tokens('(a): 1'))
        assert SemanticPredicates.isNamedPropertyArg(tokens('((a)): 1'))
        assert SemanticPredicates.isNamedPropertyArg(tokens('[a]: 1'))
        assert SemanticPredicates.isNamedPropertyArg(tokens('[a[0]]: 1'))
        assert SemanticPredicates.isNamedPropertyArg(tokens('[a?[0]]: 1'))

        assert !SemanticPredicates.isNamedPropertyArg(tokens('(a) + 1'))
        assert !SemanticPredicates.isNamedPropertyArg(tokens('[a] + 1'))
        assert !SemanticPredicates.isNamedPropertyArg(tokens('(a'))
        assert !SemanticPredicates.isNamedPropertyArg(tokens('[a'))
        assert !SemanticPredicates.isNamedPropertyArg(tokens('+'))
        assert !SemanticPredicates.isNamedPropertyArg(tokens(''))
    }

    @Test
    void 'capitalized empty call handles qualified names newlines and non-matching inputs'() {
        assert SemanticPredicates.isCapitalizedEmptyCall(tokens('None()'))
        assert SemanticPredicates.isCapitalizedEmptyCall(tokens('None(\n)'))
        assert SemanticPredicates.isCapitalizedEmptyCall(tokens('Opt.None()'))
        assert SemanticPredicates.isCapitalizedEmptyCall(tokens('a.b.None(\n\n)'))

        assert !SemanticPredicates.isCapitalizedEmptyCall(tokens('123'))
        assert !SemanticPredicates.isCapitalizedEmptyCall(tokens('foo()'))
        assert !SemanticPredicates.isCapitalizedEmptyCall(tokens('None(1)'))
        assert !SemanticPredicates.isCapitalizedEmptyCall(tokens('None + 1'))
        assert !SemanticPredicates.isCapitalizedEmptyCall(tokens('Opt.none()'))
        assert !SemanticPredicates.isCapitalizedEmptyCall(tokens('Opt.None(1)'))
        assert !SemanticPredicates.isCapitalizedEmptyCall(tokens('Opt.'))
        assert !SemanticPredicates.isCapitalizedEmptyCall(tokens('Opt.123'))
        assert !SemanticPredicates.isCapitalizedEmptyCall(tokens('Opt.None + 1'))

        // Synthetic default-channel NL between '(' and ')' exercises the explicit NL-skip loops
        TokenStream directWithNl = new CommonTokenStream(new ListTokenSource([
                new CommonToken(GroovyParser.CapitalizedIdentifier, 'None'),
                new CommonToken(GroovyParser.LPAREN, '('),
                new CommonToken(GroovyParser.NL, '\n'),
                new CommonToken(GroovyParser.RPAREN, ')')
        ]))
        assert SemanticPredicates.isCapitalizedEmptyCall(directWithNl)

        TokenStream qualifiedWithNl = new CommonTokenStream(new ListTokenSource([
                new CommonToken(GroovyParser.Identifier, 'a'),
                new CommonToken(GroovyParser.DOT, '.'),
                new CommonToken(GroovyParser.CapitalizedIdentifier, 'None'),
                new CommonToken(GroovyParser.LPAREN, '('),
                new CommonToken(GroovyParser.NL, '\n'),
                new CommonToken(GroovyParser.RPAREN, ')')
        ]))
        assert SemanticPredicates.isCapitalizedEmptyCall(qualifiedWithNl)
    }

    @Test
    void 'invalid local variable declaration covers primitives void modifiers generics arrays and EOF'() {
        assert SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('1 + 2'))
        assert SemanticPredicates.isInvalidLocalVariableDeclaration(tokens(''))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('def x = 1'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('int x'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('int[] x'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('int @Anno x'))
        assert SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('int + 1'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('void x = null'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('void[] x'))
        assert SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('void x'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('List<String> x'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('String[] x'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('String @Anno x'))
        assert SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('String()'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('foo x = 1'))
        assert SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('foo x'))
        assert SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('foo.'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('foo.Bar @Anno x'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('foo.bar[] x'))
        assert !SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('foo.bar x = 1'))
        assert SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('foo.bar x'))
        assert SemanticPredicates.isInvalidLocalVariableDeclaration(tokens('foo.Bar()'))

        // Supplementary UTF-16 surrogate pairs and lone surrogate in GString placeholder check
        assert SemanticPredicates.isFollowedByJavaLetterInGString([LA: { int i -> i == 1 ? 0xD835 : 0xDC00 }] as CharStream)
        assert !SemanticPredicates.isFollowedByJavaLetterInGString([LA: { int i -> i == 1 ? 0xD83D : 0xDE00 }] as CharStream)
        assert !SemanticPredicates.isFollowedByJavaLetterInGString([LA: { int i -> i == 1 ? 0xD835 : (int) 'a' }] as CharStream)
        assert !SemanticPredicates.isFollowedByJavaLetterInGString([LA: { int i -> i == 1 ? 0xD835 : 0xE000 }] as CharStream)
    }

    @Test
    void 'annotated loop statement handles non-annotation and truncated inputs safely'() {
        assert !SemanticPredicates.isAnnotatedLoopStatement(tokens('for (x in y) {}'))
        assert !SemanticPredicates.isAnnotatedLoopStatement(tokens('@'))
        assert !SemanticPredicates.isAnnotatedLoopStatement(tokens('@A.'))
        assert !SemanticPredicates.isAnnotatedLoopStatement(tokens('@A(1'))
        assert SemanticPredicates.isAnnotatedLoopStatement(tokens('@A(1) @B for (x in y) {}'))
    }

    @Test
    void 'colon sensitive constructs and DSL named argument chains parse cleanly'() {
        [
                'assert foo(a: 1) : "msg"',
                'assert foo({ dsl a: 1 }) : "msg"',
                'def r = cond ? foo(a: 1) : bar(b: 2)',
                'def r = cond ? { dsl a: 1 } : { dsl b: 2 }',
                'foo cond ? a : b',
                'switch (x) { case foo(a): break; case { dsl a: 1 }: break; default: break }',
                'def s = switch (x) { case foo(a) -> 1; case { dsl a: 1 } -> 2; default -> 3 }',
                'dsl a: 1, b: 2 chain c: 3, (k): 4, [k]: 5, "$k": 6, *: m',
                'if (a) b else c',
                'if (a) b\nelse c',
                'if (a) b; else c',
                'if (a) b;\nelse c'
        ].each { src ->
            GroovyLangParser p = parser(src)
            assert p.compilationUnit() != null
            assert 0 == p.numberOfSyntaxErrors: "Failed to parse `${src}`"
        }

        // Verify parser.reset() cleanly resets level counters for reuse
        GroovyLangParser reusable = parser('assert a : b')
        assert reusable.compilationUnit() != null
        reusable.setInputStream(tokens('dsl a: 1, b: 2'))
        reusable.reset()
        assert reusable.compilationUnit() != null
        assert 0 == reusable.numberOfSyntaxErrors
    }

    @Test
    void 'enum classBody split preserves ClassBodyContext type and t == 2'() {
        [
                'enum E {}',
                'enum E { ; }',
                'enum E { int x = 1 }',
                'enum E { A, B }',
                'enum E { A, }',
                'enum E { A, B; int x = 1; void m() {} }',
                'enum E { @Deprecated A(1) { void m() {} }, B; }'
        ].each { src ->
            GroovyLangParser p = parser(src)
            def cu = p.compilationUnit()
            assert 0 == p.numberOfSyntaxErrors: "Failed to parse `${src}`"
            List<GroovyParser.ClassBodyContext> bodies = []
            new GroovyParserBaseVisitor<Void>() {
                @Override
                Void visitClassBody(GroovyParser.ClassBodyContext ctx) {
                    bodies << ctx
                    return super.visitClassBody(ctx)
                }
            }.visit(cu)
            assert !bodies.isEmpty()
            assert bodies[0].t == 2: "enumClassBody must populate outer ClassBodyContext.t == 2 for `${src}`"
            if (bodies.size() > 1) {
                assert bodies[1].t == 0: "anonymous enum constant body must keep t == 0 for `${src}`"
            }
        }
    }

    private static GroovyParser.ExpressionContext parseExpression(String source) {
        GroovyLangParser parser = parser(source)
        GroovyParser.ExpressionContext expression = parser.expression()

        assert 0 == parser.numberOfSyntaxErrors: "Failed to parse `${source}`"
        assert Token.EOF == parser.currentToken.type: "Unconsumed tokens remain after parsing `${source}`"

        return expression
    }

    private static TokenStream tokens(String source) {
        CommonTokenStream tokenStream = new CommonTokenStream(new GroovyLangLexer(CharStreams.fromString(source)))
        tokenStream.fill()
        return tokenStream
    }

    private static GroovyLangParser parser(String source) {
        return new GroovyLangParser(tokens(source))
    }
}
