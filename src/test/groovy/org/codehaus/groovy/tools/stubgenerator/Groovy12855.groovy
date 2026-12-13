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

final class Groovy12855 extends StringSourcesStubTestCase {

    @Override
    Map<String, String> provideSources() {
        [
            'foo/Holder.groovy': '''
                package foo

                class Holder {
                    final Object value

                    public <T> Holder(T value) {
                        this.value = value
                    }

                    public <N extends Number> Holder(N first, int count) {
                        this.value = first * count
                    }
                }
            ''',
            'foo/WithDefault.groovy': '''
                package foo

                class WithDefault {
                    final Object value

                    public <T> WithDefault(T value, int count = 1) {
                        this.value = [value] * count
                    }
                }
            ''',
            'foo/SubHolder.groovy': '''
                package foo

                class SubHolder extends Holder {
                    SubHolder(String s) {
                        super(s)
                    }
                }
            ''',
            'foo/Tag.groovy': '''
                package foo

                enum Tag {
                    A('a'), B(2)

                    final Object value

                    <T> Tag(T value) {
                        this.value = value
                    }
                }
            ''',
            'foo/Ranked.groovy': '''
                package foo

                enum Ranked {
                    LOW([1, 2] as Integer[]), HIGH([3, 4] as Integer[])

                    final Object top

                    <C extends Comparable<C>> Ranked(C[] values) {
                        this.top = values.max()
                    }
                }
            ''',
            'foo/JavaUser.java': '''
                package foo;

                public class JavaUser {
                    public static Object holder() {
                        return new Holder("q").getValue();
                    }

                    public static Object scaled() {
                        return new Holder(3, 2).getValue();
                    }

                    public static Object defaulted() {
                        return new WithDefault("w").getValue();
                    }

                    public static Object sub() {
                        return new SubHolder("s").getValue();
                    }

                    public static Object tag() {
                        return Tag.B.getValue();
                    }

                    public static Object ranked() {
                        return Ranked.HIGH.getTop();
                    }
                }
            '''
        ]
    }

    @Override
    void verifyStubs() {
        String holderStub = stubJavaSourceFor('foo.Holder')
        assert holderStub =~ /<T>\s*Holder\s*\(\s*T\s+\w+\s*\)/
        assert holderStub =~ /<N extends java\.lang\.Number>\s*Holder\s*\(\s*N\s+\w+\s*,\s*int\s+\w+\s*\)/

        // the constructor generated for the default argument keeps its type parameter
        String defaultStub = stubJavaSourceFor('foo.WithDefault')
        assert defaultStub =~ /<T>\s*WithDefault\s*\(\s*T\s+\w+\s*\)/
        assert defaultStub =~ /<T>\s*WithDefault\s*\(\s*T\s+\w+\s*,\s*int\s+\w+\s*\)/

        // a call to a generic constructor passes a null cast to the erasure
        String subStub = stubJavaSourceFor('foo.SubHolder')
        assert subStub.contains('super ((java.lang.Object)null);')

        String tagStub = stubJavaSourceFor('foo.Tag')
        assert tagStub =~ /<T>\s*Tag\s*\(\s*T\s+\w+\s*\)/
        assert tagStub.contains('A((java.lang.Object)null), B((java.lang.Object)null);')

        String rankedStub = stubJavaSourceFor('foo.Ranked')
        assert rankedStub.contains('LOW((java.lang.Comparable[])null), HIGH((java.lang.Comparable[])null);')

        Class<?> javaUser = loader.loadClass('foo.JavaUser')
        assert javaUser.holder() == 'q'
        assert javaUser.scaled() == 6
        assert javaUser.defaulted() == ['w']
        assert javaUser.sub() == 's'
        assert javaUser.tag() == 2
        assert javaUser.ranked() == 4
    }
}
