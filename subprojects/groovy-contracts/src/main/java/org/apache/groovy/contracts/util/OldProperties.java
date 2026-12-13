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
package org.apache.groovy.contracts.util;

import org.apache.groovy.lang.annotation.GroovyABI;

import java.io.Serial;
import java.util.HashMap;

/**
 * The {@code old} map of a postcondition of an interface method that has a body. It holds the entry values
 * the compiler found referenced as {@code old.name}. Reading any other name is an error: a postcondition
 * inherited from a separately compiled interface may refer to a name the compiler could not see, and
 * {@code null} would be taken for that name's value.
 */
public class OldProperties extends HashMap<String, Object> {

    @Serial private static final long serialVersionUID = 1L;

    private final String method;

    /**
     * Creates an empty snapshot.
     *
     * @param method the interface method the snapshot is for, for use in messages
     */
    @GroovyABI(since = "6.0.2")
    public OldProperties(final String method) {
        this.method = method;
    }

    /**
     * Returns the entry value recorded for the given name.
     *
     * @param name the name of a parameter or a property of the interface
     * @return the recorded value
     * @throws IllegalStateException if no value was recorded for the name
     */
    @Override
    public Object get(final Object name) {
        if (!containsKey(name)) {
            throw new IllegalStateException("[groovy-contracts] 'old." + name + "' was not recorded for " + method
                    + ". Only names written as 'old.name' in a postcondition compiled together with that method are recorded."
                    + " If the postcondition is inherited from a separately compiled interface, add a postcondition that uses 'old."
                    + name + "' to " + method + ".");
        }
        return super.get(name);
    }
}
