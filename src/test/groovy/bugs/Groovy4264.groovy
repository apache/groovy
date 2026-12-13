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

import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.shouldFail

final class Groovy4264 {

    @Test
    void testSubClassHavingMainEntryPoint() {
        def ex = shouldFail RuntimeException, '''
            class B4264 extends A4264 {
                static main(args){
                    throw new RuntimeException('B4264#main() called correctly')
                }
            }
            class A4264 {
            }
        '''
        assert ex.message.contains('B4264#main() called correctly')
    }

    // This scenario used to work correctly. Just added to ensure that there is no change in behavior.
    @Test
    void testScriptExecutionTakingPreferenceOverClasses() {
        def ex = shouldFail RuntimeException, '''
            class Y4264 extends X4264 {
                static main(args){
                    throw new RuntimeException('X4264#main() called correctly')
                }
            }
            class X4264 {
            }
            throw new RuntimeException('Script class executed correctly')
        '''
        assert ex.message.contains('Script class executed correctly')
    }
}
