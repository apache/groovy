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
package groovy.transform;

import org.apache.groovy.lang.annotation.Incubating;
import org.codehaus.groovy.transform.GroovyASTTransformationClass;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Makes statically compiled code follow Java's rules for {@code float} arithmetic.
 * <p>
 * Groovy computes arithmetic on {@code float} operands in {@code double}. That keeps more precision
 * in intermediate results, but the result can differ from Java's, and the bytecode is unsuitable for
 * tools that compile it for a device without 64-bit floating point, such as some GPUs.
 * Within the annotated class, method or constructor, including its closures, lambdas and inner classes:
 * <ul>
 *   <li>{@code +}, {@code -}, {@code *}, {@code /}, {@code %} and their compound assignment forms
 *       have a {@code float} result and are computed in {@code float}, if one operand is a {@code float}
 *       and the other is a {@code float} or an integral primitive;</li>
 *   <li>{@code <}, {@code <=}, {@code >}, {@code >=}, {@code ==} and {@code !=} compare such
 *       operands as {@code float} values.</li>
 * </ul>
 * For example:
 * <pre class="groovyTestCase">
 * import groovy.transform.*
 *
 * {@code @CompileStatic}
 * float usual(float a, float b, float c) { a * b + c }
 *
 * {@code @CompileStatic} {@code @FloatMath}
 * float likeJava(float a, float b, float c) { a * b + c }
 *
 * assert usual(0.1f, 1.6f, 0.3f) == 0.46f
 * assert likeJava(0.1f, 1.6f, 0.3f) == 0.46000004f
 * </pre>
 * As in Java, an {@code int} or {@code long} operand is converted to {@code float}, which can lose
 * precision for a large value.
 * <p>
 * Other operations are unaffected: those with a {@code double}, {@code BigDecimal} or wrapper type operand
 * (so use {@code a * 2.5f} and not {@code a * 2.5}), the power operator {@code **} and the
 * comparison operator {@code <=>}.
 * <p>
 * The annotated code must be statically compiled; it is a compilation error if none of it is.
 * In an annotated class, methods that are not statically compiled are unaffected.
 *
 * @see CompileStatic
 * @since 7.0.0
 */
@Documented
@Incubating
@Retention(RetentionPolicy.SOURCE)
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.CONSTRUCTOR})
@GroovyASTTransformationClass("org.codehaus.groovy.transform.FloatMathASTTransformation")
public @interface FloatMath {
}
