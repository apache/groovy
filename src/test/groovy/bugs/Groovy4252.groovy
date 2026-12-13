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
package bugs

import org.codehaus.groovy.control.CompilationFailedException
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript
import static groovy.test.GroovyAssert.shouldFail

final class Groovy4252 {

    @Test
    void testClosureListExprUsageValid() {
        assertScript '''
            for (int i = 0; i < 5; i++) { println i }
        '''
    }

    @Test
    void testClosureListExprUsageInvalid1() {
        def err = shouldFail CompilationFailedException, '''
            [].bar(1;2;3)
        '''
        assert err.message =~ /Expression list of the form \(a; b; c\) is not supported in this context|Unexpected( input:)? '\('/
    }

    @Test
    void testClosureListExprUsageInvalid2() {
        def err = shouldFail CompilationFailedException, '''
            def x = (1;2;3)
        '''
        assert err.message =~ /Expression list of the form \(a; b; c\) is not supported in this context|Unexpected ';'/
    }

    @Test
    void testClosureListExprUsageInvalid3() {
        def err = shouldFail CompilationFailedException, '''
            [].for(1;2;3){println "in loop"}
        '''
        assert err.message =~ /Expression list of the form \(a; b; c\) is not supported in this context|Unexpected( input:)? '\('/
    }

    @Test
    void testClosureListExprUsageInvalid4() {
        def err = shouldFail CompilationFailedException, '''
            class Crasher {
                public void m() {
                    def fields = [1,2,3]
                    def expectedFieldNames = ['patentnumber','status']. // <--
                    for (int i=0; i<fields.size(); i++) {
                        Object f = fields[i]
                        System.out.println(f)
                    }
                }
            }
        '''
        assert err.message =~ /Expression list of the form \(a; b; c\) is not supported in this context|Unexpected input:|Missing '\)'/
    }
}
