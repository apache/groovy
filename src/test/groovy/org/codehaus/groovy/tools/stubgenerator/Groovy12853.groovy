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
package org.codehaus.groovy.tools.stubgenerator

final class Groovy12853 extends StringSourcesStubTestCase {

    @Override
    Map<String, String> provideSources() {
        [
            'foo/Color.groovy': '''
                package foo

                enum Color {
                    RED(1),
                    GREEN(2)

                    final int code

                    Color(int code) {
                        this.code = code
                    }
                }
            ''',
            'foo/Overloaded.groovy': '''
                package foo

                enum Overloaded {
                    ONE(1),
                    TWO(2, 'two')

                    final int code
                    final String label

                    Overloaded(int code) {
                        this(code, '')
                    }

                    Overloaded(int code, String label) {
                        this.code = code
                        this.label = label
                    }
                }
            ''',
            'foo/WithDefault.groovy': '''
                package foo

                enum WithDefault {
                    SMALL,
                    LARGE(10)

                    final int size

                    WithDefault(int size = 1) {
                        this.size = size
                    }
                }
            ''',
            'foo/EmptyEnum.groovy': '''
                package foo

                enum EmptyEnum {
                    EmptyEnum(String label) {}
                }
            ''',
            'foo/Plain.groovy': '''
                package foo

                enum Plain {
                    A, B
                }
            ''',
            'foo/Shape.groovy': '''
                package foo

                enum Shape {
                    SQUARE(4) { int area(int s) { s * s } },
                    TRIANGLE(3) { int area(int s) { s * s / 2 } }

                    final int sides

                    Shape(int sides) {
                        this.sides = sides
                    }

                    abstract int area(int s)
                }
            ''',
            'foo/JavaUser.java': '''
                package foo;

                public class JavaUser {
                    public static int redCode() {
                        return Color.RED.getCode();
                    }

                    public static String twoLabel() {
                        return Overloaded.TWO.getLabel();
                    }

                    public static int smallSize() {
                        return WithDefault.SMALL.getSize();
                    }

                    public static int squareArea() {
                        return Shape.SQUARE.area(3);
                    }
                }
            '''
        ]
    }

    @Override
    void verifyStubs() {
        String colorStub = stubJavaSourceFor('foo.Color')
        assert colorStub =~ /Color\s*\(\s*int\s+\w+\s*\)/
        assert colorStub.contains('RED((int)0), GREEN((int)0);')

        String overloadedStub = stubJavaSourceFor('foo.Overloaded')
        assert overloadedStub =~ /Overloaded\s*\(\s*int\s+\w+\s*\)/
        assert overloadedStub =~ /Overloaded\s*\(\s*int\s+\w+\s*,\s*java\.lang\.String\s+\w+\s*\)/

        String defaultStub = stubJavaSourceFor('foo.WithDefault')
        assert defaultStub =~ /WithDefault\s*\(\s*\)/
        assert defaultStub =~ /WithDefault\s*\(\s*int\s+\w+\s*\)/
        assert defaultStub.contains('SMALL, LARGE;')

        String emptyStub = stubJavaSourceFor('foo.EmptyEnum')
        assert emptyStub =~ /EmptyEnum\s*\(\s*java\.lang\.String\s+\w+\s*\)/

        String plainStub = stubJavaSourceFor('foo.Plain')
        assert plainStub.contains('A, B;')

        // constant class bodies are not stubbed; the constants still get dummy arguments
        String shapeStub = stubJavaSourceFor('foo.Shape')
        assert shapeStub =~ /Shape\s*\(\s*int\s+\w+\s*\)/
        assert shapeStub.contains('SQUARE((int)0), TRIANGLE((int)0);')

        Class<?> javaUser = loader.loadClass('foo.JavaUser')
        assert javaUser.redCode() == 1
        assert javaUser.twoLabel() == 'two'
        assert javaUser.smallSize() == 1
        assert javaUser.squareArea() == 9
    }
}
