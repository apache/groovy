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

import static groovy.test.GroovyAssert.assertScript

final class Groovy4119 {

    @Test
    void testThis$0PassingInSuperCallWithinInnerClasses() {
        assertScript '''
            class Test4119 {
                void foo() {
                    new B4119()
                }
                class A4119 {
                }
                class B4119 extends A4119 {
                }
            }

            new Test4119().foo()
        '''
    }
}
