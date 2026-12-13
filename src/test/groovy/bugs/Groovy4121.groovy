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

import org.codehaus.groovy.control.MultipleCompilationErrorsException
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.shouldFail

final class Groovy4121 {

    @Test
    void testAssignmentToAFieldMadeFinalByImmutable() {
        def err = shouldFail MultipleCompilationErrorsException, '''
            @groovy.transform.Immutable
            class Account4121 {
                String customer
                BigDecimal balance
                Account4121 deposit(amount) {
                    balance = balance + amount
                    this
                }
            }

            def acc = new Account4121(0.0, 'Test')
            acc.deposit(3.1)
            assert 3.1 == acc.balance
        '''
        assert err.message =~ /cannot modify final field 'balance' outside of constructor/
    }
}
